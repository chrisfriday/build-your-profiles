package com.chrisfriday.driverprofiles;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.chrisfriday.driverprofiles.profiles.Arrival;
import com.chrisfriday.driverprofiles.profiles.ArrivalSequence;
import com.chrisfriday.driverprofiles.profiles.CarBackend;
import com.chrisfriday.driverprofiles.profiles.CarState;
import com.chrisfriday.driverprofiles.profiles.Profile;
import com.chrisfriday.driverprofiles.profiles.ProfileStore;
import com.chrisfriday.driverprofiles.profiles.Scheduler;

import java.io.IOException;

/**
 * Watches the car for the moment it comes on and puts the floating picker up (spec 8): nobody is recognised, the driver taps
 * their name. The waiting and the order of it are {@link ArrivalSequence}; the decision is {@link Arrival}.
 * This class is the Android side of both: it lends them the car's reading and starts the overlay. Also asks "update this
 * profile?" when seat or mirrors changed and the car is parked (spec 7.2).
 */
final class StartupController implements CarBackend.CarListener {
    private static final long PARK_CHECK_DELAY_MS = 800;

    private final Context app;
    private final CarBackend car;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ArrivalSequence sequence;

    StartupController(Context app, CarBackend car) {
        this.app = app;
        this.car = car;
        this.sequence = new ArrivalSequence(new Scheduler() {
            @Override public long now() { return Cars.now(); }
            @Override public void after(long delayMs, Runnable r) { h.postDelayed(r, delayMs); }
        }, new ArrivalSequence.Inputs() {
            @Override public ProfileStore store() { return Cars.store(StartupController.this.app); }
            @Override public boolean stateKnown() { return StartupController.this.car.stateKnown(); }
            @Override public boolean carOn() { return StartupController.this.car.state().power != CarState.Power.OFF; }
            @Override public boolean driving() { return !StartupController.this.car.state().isParked(); }
            @Override public boolean switchedOff() { return Cars.switchedOff(StartupController.this.app); }
            @Override public Arrival.Facts facts() {
                return new Arrival.Facts(StartupController.this.car.state(), StartupOverlay.available(StartupController.this.app));
            }
        }, new ArrivalSequence.Effects() {
            @Override public void carryOut(Arrival.Decision d) throws IOException { StartupController.this.carryOut(d); }
            @Override public void switchOnAnswered() { Cars.loadHistory(StartupController.this.app).switchOnAnswered(); }
            @Override public void carSwitchedOff() {
                Cars.changeDetector.reset();
                ProfileService.driveStart.onCarOff();   // a short switch-off can fall between two polls
                Cars.loadHistory(StartupController.this.app).switchedOff();
            }
            @Override public void log(String line) { Log.i(Cars.TAG, line); StartupLog.write(StartupController.this.app, line); }
        });
    }

    /** What the last start-up decided, for DUMP. */
    String lastDecision() { return sequence.lastDecision(); }

    /** The service started. */
    void onStart() { sequence.onStart(); }

    /** The screen woke (SCREEN_ON / USER_PRESENT from the service): treat it as a possible arrival. */
    void onScreenWake() { sequence.onScreenWake(); }

    /** Debug: drop what keeps a wake quiet, the time of the last check. */
    void clearGuard() { sequence.clearGuard(); }

    // ---- car events ---------------------------------------------------------------------------------

    @Override public void onPower(CarState.Power p) {
        if (p == CarState.Power.OFF) { Cars.makeRoom(app).onPowerOff(); sequence.onPowerOff(); }
        else if (p == CarState.Power.ON) sequence.onPowerOn();   // fallback when no unlock was seen
    }

    @Override public void onGear(CarState.Gear g, int kph) {
        Cars.changeDetector.gear(g, android.os.SystemClock.elapsedRealtime());
        logMirrors(g);
        Cars.makeRoom(app).gear(g, kph);
        if (CarState.parked(g, kph)) h.postDelayed(this::checkChanges, PARK_CHECK_DELAY_MS);
    }


    /** Do what an Arrival decided. */
    private void carryOut(Arrival.Decision d) throws IOException {
        if (d.kind == Arrival.Kind.SKIP) return;
        if (CheckPanel.isOpen()) { Log.i(Cars.TAG, "start-up: left alone while settings are being checked"); StartupLog.write(app, "start-up: left alone while settings are being checked"); return; }
        StartupLog.write(app, "start-up: showing the picker");
        StartupOverlay.show(app, d.preselectId);   // a small window that waits for a tap: nothing loads by itself
    }

    // ---- seat / mirror prompt (spec 7.2) ---------------------------------------------------------------

    private CarState.Gear mirrorGear;

    /**
     * What Reverse does to the mirrors on a real car is not known (whether they come back, how long it takes, what the car says meanwhile), so each
     * time it is used the readings are kept in /sdcard/Android/data/(the app)/files/mirror-log.txt: going in, coming out, and for a while after.
     */
    private void logMirrors(CarState.Gear g) {
        CarState.Gear was = mirrorGear;
        mirrorGear = g;
        if (g == was) return;
        if (g == CarState.Gear.R) noteMirrors("into R");
        if (was == CarState.Gear.R) {
            noteMirrors("left R for " + g);
            for (int s : new int[]{2, 4, 6, 10, 15, 25}) h.postDelayed(() -> noteMirrors(s + " s after R"), s * 1000L);
        }
    }

    private void noteMirrors(String when) {
        String r = car.mirrorTiltReadings();
        if (r == null) return;
        java.io.File f = new java.io.File(app.getExternalFilesDir(null), "mirror-log.txt");   // where adb can read it from the release build, as the car report is
        try (java.io.FileWriter w = new java.io.FileWriter(f, f.length() < 200_000)) {   // starts over rather than growing for ever
            w.write(new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + " " + when + ": " + r + "\n");
        } catch (IOException e) {
            Log.w(Cars.TAG, "mirror log: " + e);
        }
    }

    /** The same look again, a little later. */
    private final Runnable mirrorCheck = this::checkChanges;

    /** The car has been put in Park: look for settings the driver changed since the profile was applied. */
    private void checkChanges() {
        h.removeCallbacks(mirrorCheck);
        if (Cars.loadFlow(app).busy()) { h.postDelayed(mirrorCheck, PARK_CHECK_DELAY_MS); return; }   // a Load is changing the settings right now: look when it is done
        Profile a = Cars.active(app);
        if (a == null || !a.offerSaveChanges) return;
        if (Cars.loader(app).moving(a.id, Cars.now())) {   // a move that waited for Park has just begun: look when it is over
            if (car.state().isParked()) h.postDelayed(mirrorCheck, PARK_CHECK_DELAY_MS);
            return;
        }
        boolean pendingMove = !Cars.loader(app).queued().isEmpty();
        boolean unanswered = Cars.changeDetector.waiting() != null;
        java.util.Map<com.chrisfriday.driverprofiles.profiles.Setting, java.util.Map<String, Object>> now = com.chrisfriday.driverprofiles.profiles.ChangeDetector.readings(a, car);
        Cars.makeRoom(app).hide(a, now);
        com.chrisfriday.driverprofiles.profiles.ChangeDetector.leaveUnfinished(a, now, Cars.loader(app).leftShort(a.id));
        long wait = Cars.changeDetector.holdTiltedMirrors(now, android.os.SystemClock.elapsedRealtime());
        if (wait > 0 && car.state().isParked()) h.postDelayed(mirrorCheck, wait);   // look again once the mirrors are back up
        com.chrisfriday.driverprofiles.profiles.ChangeDetector.Prompt pr = Cars.changeDetector.check(a, car.state(), pendingMove, now);
        if (pr != null) ChangesPromptActivity.ask(app);   // up already, it takes in the new question
        else if (unanswered && Cars.changeDetector.waiting() == null) ChangesPromptActivity.close();   // put back since: nothing left to ask
    }
}
