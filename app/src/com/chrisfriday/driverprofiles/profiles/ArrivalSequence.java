package com.chrisfriday.driverprofiles.profiles;

import java.io.IOException;

/**
 * What happens between a sign that a driver has arrived and the moment {@link Arrival} is asked who it is: wait for the
 * car to settle, wait for the car to say what it is doing, ask once, and carry out what was decided. It owns the
 * time and the rules of that wait, so every sign of an Arrival (power on, a screen wake, the app starting) reaches one
 * sequence:
 *
 * <ul>
 * <li>Power on and a screen wake do the same, unless a check was made in the last {@link #RETRIGGER_MS} and the car has not
 * been switched off since.</li>
 * <li>A check with no reading from the car yet waits {@link #RETRY_MS} and looks again, up to {@link #MAX_RETRIES} times,
 * and then decides anyway.</li>
 * <li>Switching the car off drops a check that is waiting, or waiting for the car's reading.</li>
 * <li>The app starting while the car is already on counts as the car coming on (BYD stops the app at switch-off,
 * so a switch-on can start it with no event to say so).</li>
 * </ul>
 *
 * Time, threads and Android sit behind {@link Scheduler}, {@link Inputs} and {@link Effects}; pure Java, so the Mac unit tests
 * run the whole sequence with a hand-stepped clock. State is changed under the lock; Inputs and Effects are called outside it.
 */
public final class ArrivalSequence {

    public static final long SETTLE_MS = 1500;
    public static final long RETRIGGER_MS = 120_000;
    static final long RETRY_MS = 2000;
    static final int MAX_RETRIES = 10;
    /** At the app's start there is no sign to lose by waiting, and a head unit that has just booted is slow to answer: two minutes. */
    static final int START_LOOKS = 60;

    /** What the sequence asks of the app. Each call may fail with an IOException; the sequence logs it and goes on. */
    public interface Inputs {
        ProfileStore store();
        /** The car has said what gear and power it is in (the real car says nothing for the first seconds after the app starts). */
        boolean stateKnown();
        /** The car reads as switched on. */
        boolean carOn();
        /** The car has been switched off since the last Load or question. */
        boolean switchedOff();
        /** Everything the decision needs, as it is at the time of asking. */
        Arrival.Facts facts() throws IOException;
    }

    public interface Effects {
        /** Do what an Arrival decided: load, show a picker, or nothing. */
        void carryOut(Arrival.Decision d) throws IOException;
        /** A decision to answer a switch-on was made (see {@link Arrival.Decision#answersSwitchOn}). */
        void switchOnAnswered();
        /** The car was switched off: forget what belongs to the last drive. */
        void carSwitchedOff();
        void log(String line);
    }

    private final Arrival arrival = new Arrival();
    private final Scheduler scheduler;
    private final Inputs in;
    private final Effects out;
    private boolean pending;
    private long lastEval;
    private int retries;
    /** Bumped by a switch-off, so a check still waiting knows it is out of date. */
    private int generation;

    public ArrivalSequence(Scheduler scheduler, Inputs in, Effects out) {
        this.scheduler = scheduler;
        this.in = in;
        this.out = out;
    }

    // ---- signs of an arrival ----------------------------------------------------------------------

    /** The car came on. A check is made unless one was just made and the car has not been off since. */
    public void onPowerOn() { sign("power on"); }

    /** The screen woke: the same as the car coming on. */
    public void onScreenWake() { sign("screen wake"); }

    /** A sign of arrival: log it, and say so when it is passed over. */
    private void sign(String what) {
        long last;
        synchronized (this) { last = lastEval; }
        long ago = scheduler.now() - last;
        if (due()) {
            out.log("start-up: " + what + ", checking in " + SETTLE_MS / 1000.0 + " s");
            schedule();
        } else out.log("start-up: " + what + " passed over, a check was made " + ago / 1000 + " s ago and no switch-off was seen since");
    }

    /** The app started. With the floating picker, a car found already on gets the same check as one that has just come on. */
    public void onStart() {
        out.log("start-up: the app started");
        scheduler.after(SETTLE_MS, () -> lookAtStart(0));
    }

    private void lookAtStart(int looked) {
        if (!in.stateKnown()) {
            if (looked < START_LOOKS) scheduler.after(RETRY_MS, () -> lookAtStart(looked + 1));
            else out.log("start-up: gave up after " + START_LOOKS * RETRY_MS / 1000 + " s, the car never gave a first reading");
        }
        else if (in.carOn()) { out.log("start-up: the app started with the car already on" + (looked > 0 ? " (first reading after " + looked * RETRY_MS / 1000 + " s)" : "")); onPowerOn(); }
        else out.log("start-up: the app started and the car is off");
    }

    public void onPowerOff() {
        out.log("start-up: power off seen");
        synchronized (this) {
            pending = false;
            retries = 0;
            generation++;   // a check posted before this does nothing
        }
        out.carSwitchedOff();
    }

    // ---- reading it back --------------------------------------------------------------------------

    /** What the last check decided, for DUMP. */
    public String lastDecision() { return arrival.lastDecision(); }

    /** Debug: forget the time of the last check, so the next wake is not taken for the same arrival. */
    public synchronized void clearGuard() { lastEval = 0; }

    // ---- the wait -----------------------------------------------------------------------------------

    private boolean due() {
        long last;
        synchronized (this) { last = lastEval; }
        return scheduler.now() - last > RETRIGGER_MS || in.switchedOff();
    }

    private void schedule() {
        final int gen;
        synchronized (this) {
            if (pending) return;
            pending = true;
            gen = generation;
        }
        scheduler.after(SETTLE_MS, () -> evaluate(gen));
    }

    private void evaluate(int gen) {
        boolean known = in.stateKnown();
        int waited;
        synchronized (this) {
            if (gen != generation) { out.log("start-up: check dropped, the car was switched off while it waited"); return; }
            if (!known && retries < MAX_RETRIES) {
                retries++;
                scheduler.after(RETRY_MS, () -> evaluate(gen));
                return;
            }
            waited = retries;
            retries = 0;
            pending = false;
            lastEval = scheduler.now();
        }
        if (waited > 0) out.log("start-up: waited " + waited + " x " + RETRY_MS / 1000 + " s for the car's first reading" + (known ? "" : ", and decided without it"));
        try {
            Arrival.Decision d = arrival.decide(in.store(), in.facts());
            out.log("start-up: " + d.decided);
            if (d.answersSwitchOn()) out.switchOnAnswered();
            out.carryOut(d);
        } catch (IOException e) {
            out.log("start-up failed: " + e);
        }
    }
}
