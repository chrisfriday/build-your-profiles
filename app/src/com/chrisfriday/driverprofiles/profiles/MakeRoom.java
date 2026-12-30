package com.chrisfriday.driverprofiles.profiles;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * "Move the seat back when you park": each time the car is put into Park the driver's seat goes back and down, so the next person can get in. One choice
 * for the car, whoever is loaded and also when nobody is. Off until the owner switches it on ({@link AppSettings#makeRoom}).
 */
public final class MakeRoom implements LateReport {
    /**
     * Both readings fall as the seat goes back and down. BYD's own seat screen sends 1 for forward and for up, 2 for back and for down, and on a real
     * Sealion 7 1 raised the reading and 2 lowered it.
     */
    static final String BACK = "horizontal", DOWN = "height";

    /** What came of asking. */
    public enum Outcome { MOVING, ALREADY, NOT_NOW, AUTO_SEAT, FAILED }

    private final CarBackend car;
    private final AppSettings settings;
    private final ProfileLoader loader;
    private final BooleanSupplier blocked;
    private final Consumer<String> log;

    /** Out of Park since the last time: the next stop in Park counts. An app that starts in a parked car has seen no driving, and moves nothing. */
    private boolean driven;
    private boolean moving;
    /** Where the last move left the seat, until the next Load. */
    private Map<String, Object> left;
    /** While still in the Park it was moved in: where the seat stood on arriving, and what {@link #left} was then. */
    private Map<String, Object> arrived, leftBefore;

    /** @param blocked something else has the seat (the check panel) */
    public MakeRoom(CarBackend car, AppSettings settings, ProfileLoader loader, BooleanSupplier blocked, Consumer<String> log) {
        this.car = car; this.settings = settings; this.loader = loader; this.blocked = blocked; this.log = log;
        loader.onWriting(this::forget);
        loader.keepAutoSeatOff(settings::makeRoom);
    }

    /** Every gear and speed the car reports. */
    public void gear(CarState.Gear g, int kph) {
        synchronized (this) {
            if (g != CarState.Gear.P) { driven = true; arrived = null; leftBefore = null; return; }
            if (!driven || !CarState.parked(g, kph)) return;
            driven = false;
        }
        if (settings.makeRoom()) log.accept("make room: " + now());
    }

    /** Move it now, as parking would, whether or not the choice is on: "Try it now". */
    public Outcome now() {
        if (blocked.getAsBoolean()) return Outcome.NOT_NOW;
        CarBackend.Capability seat = car.capability(Setting.SEAT_POSITION);
        CarState st = car.freshState();
        if (!seat.isSupported() || !st.movementAllowed() || st.mode != null && st.mode.controls(Setting.SEAT_POSITION)) return Outcome.NOT_NOW;
        if (!loader.standAside(Setting.SEAT_POSITION)) return Outcome.NOT_NOW;   // a Load is at work: the seat is its
        if (AutoSeatAdvice.isOn(car)) {   // switched on again in the car's own menu
            if (!AutoSeatAdvice.turnOff(car)) return Outcome.AUTO_SEAT;
            log.accept("make room: Automatic Driver Seat was on, switched off");
        }
        try {
            Map<String, Object> at = seat.read();
            Map<String, Object> to = target(at, settings.makeRoomBack(), settings.makeRoomDown());
            if (to.isEmpty()) return Outcome.ALREADY;
            synchronized (this) {
                if (arrived == null) { arrived = at; leftBefore = left; }
                left = at;
                moving = true;
            }
            seat.write(to);
            if (!seat.asyncWrite()) ended();
            return Outcome.MOVING;
        } catch (CarBackend.CarException e) {
            synchronized (this) { moving = false; }
            log.accept("make room: " + e.getMessage());
            return Outcome.FAILED;
        }
    }

    /** Where to send the seat: only the parts that have further to go back or down. 100 is all the way, 0 leaves that part alone. */
    static Map<String, Object> target(Map<String, Object> at, int back, int down) {
        Map<String, Object> to = new LinkedHashMap<>();
        lower(to, at, BACK, 100 - back);
        lower(to, at, DOWN, 100 - down);
        return to;
    }

    private static void lower(Map<String, Object> to, Map<String, Object> at, String part, int goal) {
        Object is = at.get(part);
        if (is instanceof Number && ((Number) is).doubleValue() - goal > Setting.MOVEMENT_TOLERANCE) to.put(part, goal);
    }

    /** The car is switching off, and the app is stopped a moment later: let go of the seat's button while there is someone to do it. */
    public void onPowerOff() {
        synchronized (this) { if (!moving) return; }
        CarBackend.Capability seat = car.capability(Setting.SEAT_POSITION);
        if (seat instanceof Movement) ((Movement) seat).halt();
        ended();
    }

    /**
     * Before the offer to save changes: what this did to the seat is taken out of {@code now}. In the Park it was moved in, the seat reads as it stood on
     * arriving, so a change the driver made on the way is still offered. After that, a seat still where it was left reads as saved.
     */
    public synchronized void hide(Profile p, Map<Setting, Map<String, Object>> now) {
        Map<String, Object> auto = now.get(Setting.EASY_ENTRY);
        Profile.Entry saved = p.settings.get(Setting.EASY_ENTRY.key);
        if (settings.makeRoom() && auto != null && saved != null && saved.config.containsKey("on")) {   // kept off by this, not by the driver
            auto = new LinkedHashMap<>(auto);
            auto.put("on", saved.config.get("on"));
            now.put(Setting.EASY_ENTRY, auto);
        }
        if (!now.containsKey(Setting.SEAT_POSITION)) return;
        if (arrived != null) now.put(Setting.SEAT_POSITION, new LinkedHashMap<>(arrived));
        Map<String, Object> was = arrived != null ? leftBefore : left;
        if (was != null) ChangeDetector.leaveUnfinished(p, now, Collections.singletonMap(Setting.SEAT_POSITION, was));
    }

    /** A Load or an Undo is about to write: the seat is the driver's again. */
    private synchronized void forget() { moving = false; left = null; arrived = null; leftBefore = null; }

    private void ended() {
        Map<String, Object> at = null;
        try { at = car.capability(Setting.SEAT_POSITION).read(); } catch (CarBackend.CarException ignored) { }   // unreadable: what was known before stays
        synchronized (this) {
            if (!moving) return;   // a Load took over meanwhile
            moving = false;
            if (at != null) left = at;
        }
    }

    private synchronized boolean mine(Setting s) { return moving && s == Setting.SEAT_POSITION; }

    @Override public void lateMismatch(Setting s, String problem) {
        if (!mine(s)) { loader.lateMismatch(s, problem); return; }
        log.accept("make room: " + (problem == null ? "done" : problem));   // the door opening is how it usually ends: nothing to tell the driver
        ended();
    }

    @Override public void lateFailure(Setting s, String problem) {
        if (!mine(s)) { loader.lateFailure(s, problem); return; }
        log.accept("make room: " + problem);
        ended();
    }
}
