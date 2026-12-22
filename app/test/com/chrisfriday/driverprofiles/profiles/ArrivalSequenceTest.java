package com.chrisfriday.driverprofiles.profiles;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Mac-side tests for ArrivalSequence: the wait before a check, a second sign being the same arrival, the car's reading
 * being waited for, and a switch-off dropping a waiting check. A hand-stepped clock and a recording
 * Effects; the decision itself is ArrivalTest's. Run by test/run.sh.
 */
public class ArrivalSequenceTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static final long T0 = 50_000_000L;

    /** The app's side: settings, the car's reading and what was done about it. */
    static final class Rig implements ArrivalSequence.Inputs, ArrivalSequence.Effects {
        ProfileStore store;
        boolean known = true, switchedOff = false;
        CarState state = ArrivalTest.PARKED;
        int factsAsked, switchOnAnswers, powerOffs;
        final List<Arrival.Decision> carried = new ArrayList<>();
        final List<String> log = new ArrayList<>();
        ManualScheduler clock = new ManualScheduler(T0);
        ArrivalSequence seq = new ArrivalSequence(clock, this, this);

        public ProfileStore store() { return store; }
        public boolean stateKnown() { return known; }
        public boolean carOn() { return state.power != CarState.Power.OFF; }
        public boolean driving() { return !state.isParked(); }
        public boolean switchedOff() { return switchedOff; }
        public Arrival.Facts facts() {
            factsAsked++;
            return new Arrival.Facts(state, true);
        }
        public void carryOut(Arrival.Decision d) { carried.add(d); }
        public void switchOnAnswered() { switchOnAnswers++; }
        public void carSwitchedOff() { powerOffs++; }
        public void log(String line) { log.add(line); }
    }

    static Rig rig() throws Exception {
        Rig r = new Rig();
        Profile[] p = new Profile[2];
        r.store = ArrivalTest.store(p);
        return r;
    }

    public static void main(String[] args) throws Exception {
        TestLang.en();
        long S = ArrivalSequence.SETTLE_MS;

        // power on is checked after the settle time, not before
        Rig r = rig();
        r.seq.onPowerOn();
        r.clock.advance(S - 1);
        check(r.factsAsked == 0 && r.carried.isEmpty(), "power on: nothing is decided before the settle time is up");
        r.clock.advance(1);
        check(r.carried.size() == 1 && r.carried.get(0).kind == Arrival.Kind.SHOW_PICKER, "power on: the picker is shown once the settle time is up");

        // a second sign inside the wait is the same arrival
        r = rig();
        r.seq.onPowerOn();
        r.clock.advance(500);
        r.seq.onPowerOn();
        r.clock.advance(5000);
        check(r.carried.size() == 1, "double sign: one check, not two");

        // a screen wake just after a check is the same arrival; after the re-trigger time, or a switch-off, it is a new one
        r = rig();
        r.seq.onPowerOn();
        r.clock.advance(S);
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 1, "wake: inside the re-trigger time it is the same arrival");
        r.clock.advance(ArrivalSequence.RETRIGGER_MS);
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 2, "wake: after the re-trigger time it is checked again");
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 2, "wake: and not again straight after");
        r.switchedOff = true;
        r.seq.onPowerOn();
        r.clock.advance(S);
        check(r.carried.size() == 3, "power on: a car switched off since the last check is checked at once");

        // a car with no reading yet is waited for, then decided about
        r = rig();
        r.known = false;
        r.seq.onPowerOn();
        r.clock.advance(S + 5 * ArrivalSequence.RETRY_MS);
        check(r.carried.isEmpty() && r.factsAsked == 0, "no reading: still waiting after five retries");
        r.known = true;
        r.clock.advance(ArrivalSequence.RETRY_MS);
        check(r.carried.size() == 1, "no reading: decided on the first retry that finds one");

        r = rig();
        r.known = false;
        r.seq.onPowerOn();
        r.clock.advance(S + ArrivalSequence.MAX_RETRIES * ArrivalSequence.RETRY_MS - 1);
        check(r.carried.isEmpty(), "no reading: ten retries are waited for");
        r.clock.advance(1);
        check(r.carried.size() == 1, "no reading: after ten retries it decides anyway");
        r.switchedOff = true;   // a new arrival: the car was switched off and on again
        r.seq.onPowerOn();
        r.clock.advance(S + ArrivalSequence.MAX_RETRIES * ArrivalSequence.RETRY_MS);
        check(r.carried.size() == 2, "no reading: a later arrival gets all ten retries again");

        // the log says how long the car's reading was waited for, so a real car's start-up can be read back
        r = rig();
        r.known = false;
        r.seq.onPowerOn();
        r.clock.advance(S + 3 * ArrivalSequence.RETRY_MS);
        r.known = true;
        r.clock.advance(ArrivalSequence.RETRY_MS);
        check(r.log.contains("start-up: waited 4 x 2 s for the car's first reading"), "log: how long the first reading was waited for");
        r = rig();
        r.known = false;
        r.seq.onPowerOn();
        r.clock.advance(S + ArrivalSequence.MAX_RETRIES * ArrivalSequence.RETRY_MS);
        check(r.log.contains("start-up: waited 10 x 2 s for the car's first reading, and decided without it"), "log: and when it decided without one");
        r = rig();
        r.seq.onPowerOn();
        r.clock.advance(S);
        check(!r.log.toString().contains("waited"), "log: nothing about waiting when the reading was there");

        // a switch-off drops a check that is waiting, and one waiting for the car's reading
        r = rig();
        r.seq.onPowerOn();
        r.clock.advance(S - 1);
        r.seq.onPowerOff();
        r.clock.advance(60_000);
        check(r.carried.isEmpty() && r.factsAsked == 0 && r.powerOffs == 1, "power off: a check waiting for the settle time is dropped");

        r = rig();
        r.known = false;
        r.seq.onPowerOn();
        r.clock.advance(S + ArrivalSequence.RETRY_MS);
        r.seq.onPowerOff();
        r.known = true;
        r.clock.advance(60_000);
        check(r.carried.isEmpty() && r.factsAsked == 0, "power off: a check waiting for the car's reading is dropped");

        // after a switch-off the next arrival is checked, once, and the dropped check does not come back
        r = rig();
        r.seq.onPowerOn();
        r.clock.advance(S - 1);
        r.seq.onPowerOff();
        r.seq.onPowerOn();
        r.clock.advance(S - 1);
        check(r.carried.isEmpty(), "after power off: the new arrival's wait starts from its own unlock");
        r.clock.advance(1);
        check(r.carried.size() == 1, "after power off: the new arrival is checked once");

        // an answer to a switch-on is reported once, and a wake in the same session is not
        r = rig();
        r.switchedOff = true;
        r.seq.onPowerOn();
        r.clock.advance(S);
        check(r.switchOnAnswers == 1, "switch-on: answered once");

        // the app starting with the car already on: checked
        r = rig();
        r.seq.onStart();
        r.clock.advance(2 * S);
        check(r.carried.size() == 1 && r.carried.get(0).kind == Arrival.Kind.SHOW_PICKER, "start, car on: the floating picker");
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 1, "start: a wake just after it is the same arrival");
        r = rig();
        r.state = new CarState(CarState.Gear.P, 0, CarState.Power.OFF, false, false, null);
        r.seq.onStart();
        r.clock.advance(60_000);
        check(r.factsAsked == 0, "start, car off: nothing");
        r = rig();
        r.known = false;
        r.seq.onStart();
        r.clock.advance(S + 40_000);
        check(r.factsAsked == 0, "start: waits for the car's first reading");
        r.known = true;
        r.clock.advance(5000);
        check(r.carried.size() == 1, "start: then checks");

        // a screen wake on the move is not a switch-on, unless the car has been off since; a power-on always is
        r = rig();
        r.state = ArrivalTest.MOVING;
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.isEmpty(), "driving: a screen wake shows nothing");
        r.switchedOff = true;
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 1 && r.carried.get(0).kind == Arrival.Kind.SHOW_PICKER, "driving, switched off since: the wake is a switch-on");
        r = rig();
        r.state = ArrivalTest.MOVING;
        r.seq.onPowerOn();
        r.clock.advance(S);
        check(r.carried.size() == 1 && r.carried.get(0).kind == Arrival.Kind.SHOW_PICKER, "power on, already in Drive: the picker is shown");

        // a head unit slow to answer is never given up on
        r = rig();
        r.known = false;
        r.seq.onStart();
        r.clock.advance(10 * 60_000);
        check(r.factsAsked == 0, "start, no reading for ten minutes: still waiting");
        r.known = true;
        r.clock.advance(ArrivalSequence.SLOW_RETRY_MS + S);
        check(r.carried.size() == 1, "start: and checks when the reading comes");

        // the screen can wake before the car is on: that check finds the car off, shows nothing, and must not stand in for the switch-on that follows
        CarState off = new CarState(CarState.Gear.P, 0, CarState.Power.OFF, false, false, null);
        r = rig();
        r.state = off;
        r.seq.onStart();
        r.clock.advance(2 * S);
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 1 && r.carried.get(0).kind == Arrival.Kind.SKIP, "car off: a screen wake shows no picker");
        r.clock.advance(28_000);
        r.state = ArrivalTest.PARKED;
        r.seq.onPowerOn();
        r.clock.advance(S);
        check(r.carried.size() == 2 && r.carried.get(1).kind == Arrival.Kind.SHOW_PICKER, "car off at the wake, on 28 s later: the picker is shown");
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 2, "...once: a wake straight after it is the same arrival");

        // clearGuard lets the next wake through
        r = rig();
        r.seq.onPowerOn();
        r.clock.advance(S);
        r.seq.clearGuard();
        r.seq.onScreenWake();
        r.clock.advance(S);
        check(r.carried.size() == 2, "clearGuard: the next wake is checked");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
