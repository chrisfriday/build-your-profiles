package com.chrisfriday.driverprofiles.profiles;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Mac-side tests for LoadFlow: a Load, the second try when the car connects late, and Undo. Everything goes through
 * load() and undo() with a hand-stepped clock; nothing sleeps. Run by test/run.sh.
 */
public class LoadFlowTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static final class Mem implements LoadHistory.Storage {
        final Map<String, Object> m = new HashMap<>();
        public String string(String key) { return (String) m.get(key); }
        public long number(String key) { Object v = m.get(key); return v == null ? 0 : (Long) v; }
        public void write(Map<String, Object> changes) {
            for (Map.Entry<String, Object> e : changes.entrySet()) { if (e.getValue() == null) m.remove(e.getKey()); else m.put(e.getKey(), e.getValue()); }
        }
    }

    static final class RecordingEffects implements LoadFlow.Effects {
        final List<String> order = new ArrayList<>(), logs = new ArrayList<>();
        public void loadedChanged() { order.add("changed"); }
        public void closePickers() { order.add("pickers"); }
        java.util.function.BooleanSupplier phoneWanted;
        public void preferPhone(Profile p, java.util.function.BooleanSupplier stillWanted) { order.add("phone:" + p.name); phoneWanted = stillWanted; }
        boolean hudAuto;
        int resumed;
        public boolean stopHudAuto() { boolean was = hudAuto; hudAuto = false; return was; }
        public void resumeHudAuto() { hudAuto = true; resumed++; }
        public void log(String line) { logs.add(line); }
        final List<String> startup = new ArrayList<>();
        @Override public void startupLog(String line) { startup.add(line); }
    }

    static final class Fixture {
        final ProfileStore store;
        final Mem mem = new Mem();
        final FakeCarBackend car = new FakeCarBackend();
        final ManualScheduler sched = new ManualScheduler(1_000_000);
        final RecordingEffects fx = new RecordingEffects();
        final LoadHistory history;
        final ProfileLoader loader = new ProfileLoader(car);
        final LoadFlow flow;
        final Profile alex, sam;

        /** Save the Profile as a screen would have, then load it by its id. */
        ProfileLoader.Result load(Profile p, boolean allowMovement) throws java.io.IOException {
            store.save(p);
            return flow.load(p.id, allowMovement);
        }

        Fixture() throws Exception {
            store = new ProfileStore(Files.createTempDirectory("lf").toFile());
            store.create("Alex", null);
            store.create("Sam", null);
            alex = store.list().get(0);
            sam = store.list().get(1);
            for (Profile p : Arrays.asList(alex, sam)) {
                tick(p, Setting.DRIVE_MODE, m("mode", "eco"));
                tick(p, Setting.SEAT_POSITION, m("horizontal", 90));
                store.save(p);
            }
            history = new LoadHistory(mem, store, s -> { });
            flow = new LoadFlow(loader, car, history, new DriveStart(), store::get, sched, fx);
        }
    }

    static Map<String, Object> m(Object... kv) { return FakeCarBackend.m(kv); }

    /** A cold morning, and Alex's seat heating set to come on by the weather. */
    static Fixture cold() throws Exception {
        Fixture f = new Fixture();
        f.alex.seatHeatBelow = 16; f.alex.seatHeatLevel = "high";
        Profile.Entry e = f.alex.entry(Setting.SEAT_CLIMATE.key);
        e.ticked = true; e.weather = true;
        f.car.command("outside", new HashMap<>(java.util.Collections.singletonMap("value", "5")));
        return f;
    }

    static Object heat(Fixture f) throws Exception { return f.car.capability(Setting.SEAT_CLIMATE).read().get("driverHeat"); }

    static void seatByWeather() throws Exception {
        Fixture f = cold();
        ProfileLoader.Result r = f.load(f.alex, true);
        check("high".equals(heat(f)) && r.applied.contains(Setting.SEAT_CLIMATE), "weather: the load turns the seat heating on: " + heat(f));
        check(f.fx.startup.toString().contains("seat by weather: outside 5"), "weather: what it did goes to the start-up log: " + f.fx.startup);
        f.flow.undo(r);
        check("off".equals(heat(f)), "weather: Undo turns the seat off again: " + heat(f));

        Fixture late = cold();
        late.car.setReady(false);
        late.car.support(Setting.SEAT_CLIMATE, false);
        ProfileLoader.Result first = late.load(late.alex, true);
        check("off".equals(late.car.dump().get("settings") instanceof Map ? ((Map<?, ?>) ((Map<?, ?>) late.car.dump().get("settings")).get(Setting.SEAT_CLIMATE.key)).get("driverHeat") : null),
                "weather, late car: nothing is written before the car is there");
        late.car.support(Setting.SEAT_CLIMATE, true);
        late.car.setReady(true);
        late.sched.advance(LoadFlow.RETRY_EVERY_MS);
        check("high".equals(heat(late)), "weather, late car: the second try turns the seat on: " + heat(late));
        late.flow.undo(first);
        check("off".equals(heat(late)), "weather, late car: Undo takes back the second try too: " + heat(late));

        Fixture refused = cold();
        refused.car.fault(FakeCarBackend.FAULT_SETTER_THROWS, true);
        ProfileLoader.Result no = refused.load(refused.alex, true);
        check(no.failures.containsKey(Setting.SEAT_CLIMATE), "weather: a refused write is a failure of the load, so the bubble says it: " + no.failures);
        check(refused.fx.startup.toString().contains("the car refused"), "weather: ...and the start-up log has it: " + refused.fx.startup);

        Fixture blind = cold();
        blind.car.command("outside", new HashMap<>(java.util.Collections.singletonMap("value", "none")));
        ProfileLoader.Result none = blind.load(blind.alex, true);
        check(!none.failures.containsKey(Setting.SEAT_CLIMATE) && !none.applied.contains(Setting.SEAT_CLIMATE), "weather: no outside reading is not a failure");
        check(blind.fx.startup.toString().contains("no usable outside temperature"), "weather: ...it goes to the start-up log: " + blind.fx.startup);

        Fixture camping = cold();
        camping.car.setMode(SpecialMode.CAMPING, true);
        ProfileLoader.Result held = camping.load(camping.alex, true);
        check("off".equals(heat(camping)) && held.skippedForMode.contains(Setting.SEAT_CLIMATE), "weather: a special mode that has the seat is left to it");
    }

    /** A car whose Climate can be told to give only some of its parts, or to keep a write waiting. */
    static CarBackend wrapped(final FakeCarBackend inner, final java.util.Set<String> missing, final java.util.concurrent.CountDownLatch[] gate) {
        return new CarBackend() {
            public String name() { return "wrapped"; }
            public Capability capability(final Setting s) {
                final Capability c = inner.capability(s);
                return new Capability() {
                    public Setting setting() { return s; }
                    public boolean isSupported() { return c.isSupported(); }
                    public Map<String, Object> read() throws CarException {
                        Map<String, Object> m = new HashMap<>(c.read());
                        if (s == Setting.CLIMATE) m.keySet().removeAll(missing);
                        return m;
                    }
                    public void write(Map<String, Object> v) throws CarException {
                        if (s == Setting.DRIVE_MODE && gate[0] != null) {
                            gate[0].countDown();
                            try { gate[1].await(10, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { throw new CarException("interrupted"); }
                        }
                        c.write(v);
                    }
                    public void addListener(SettingListener l) { c.addListener(l); }
                    public void removeListener(SettingListener l) { c.removeListener(l); }
                };
            }
            public CarState state() { return inner.state(); }
            public void addCarListener(CarListener l) { inner.addCarListener(l); }
            public void removeCarListener(CarListener l) { inner.removeCarListener(l); }
        };
    }

    /** The screens ask while a Load is held up in the car: every answer comes at once, and is the one from before it. */
    static void slowCar() throws Exception {
        final Fixture f = new Fixture();
        final java.util.concurrent.CountDownLatch[] gate = new java.util.concurrent.CountDownLatch[2];
        final ProfileLoader loader = new ProfileLoader(wrapped(f.car, new java.util.HashSet<>(), gate));
        final LoadFlow flow = new LoadFlow(loader, f.car, f.history, new DriveStart(), f.store::get, f.sched, f.fx);
        final ProfileLoader.Result first = flow.load(f.sam.id, true);
        f.car.setPower(CarState.Power.ON);
        f.car.setGear(CarState.Gear.D, 0);   // Alex's seat has to wait for Park
        gate[0] = new java.util.concurrent.CountDownLatch(1);
        gate[1] = new java.util.concurrent.CountDownLatch(1);
        Thread slow = new Thread(() -> { try { flow.load(f.alex.id, true); } catch (java.io.IOException e) { throw new RuntimeException(e); } });
        slow.start();
        check(gate[0].await(10, java.util.concurrent.TimeUnit.SECONDS), "slow car: the load is waiting for the car");
        final List<Object> got = java.util.Collections.synchronizedList(new ArrayList<>());
        Thread screen = new Thread(() -> {
            got.add(loader.current()); got.add(loader.queued()); got.add(String.valueOf(loader.notAppliedNotice(f.sam.id))); got.add(flow.latest()); got.add(flow.busy());
            loader.tick(5); loader.onPowerOff();   // the car's events come on the same thread as the screens
        });
        screen.start();
        screen.join(3_000);
        boolean waited = screen.isAlive();
        gate[1].countDown();
        slow.join(10_000);
        screen.join(10_000);
        check(!waited, "slow car: a screen that asks does not wait for the load");
        check(got.size() == 5 && got.get(0) == first && got.get(3) == first && Boolean.TRUE.equals(got.get(4)), "slow car: it is told of the last finished load, and that one is running: " + got);
        check(!flow.busy() && loader.current() != first && flow.latest() == loader.current(), "slow car: and of the new one when it is done");
        check(loader.queued().isEmpty() && loader.notAppliedNotice(f.alex.id) != null, "slow car: switched off during the load: the seat no longer waits for Park, and the page says so");
    }

    /** The car gives a part of a Setting only at the second try: Undo takes that part from there, and the rest from the first. */
    static void undoByPart() throws Exception {
        Fixture f = new Fixture();
        java.util.Set<String> missing = new java.util.HashSet<>(Arrays.asList("fan"));
        ProfileLoader loader = new ProfileLoader(wrapped(f.car, missing, new java.util.concurrent.CountDownLatch[2]));
        Map<String, Object> was = f.car.capability(Setting.CLIMATE).read();
        tick(f.alex, Setting.CLIMATE, m("driverTemp", 28));
        ProfileLoader.Result one = loader.load(f.alex, 0);
        missing.clear();
        tick(f.alex, Setting.CLIMATE, m("driverTemp", 28, "fan", 7));
        ProfileLoader.Result two = loader.load(f.alex, 1);
        check(!was.equals(f.car.capability(Setting.CLIMATE).read()), "undo by part: the loads changed the climate");
        loader.undo(two, Arrays.asList(one, two), 2);
        Map<String, Object> now = f.car.capability(Setting.CLIMATE).read();
        check(was.get("driverTemp").equals(now.get("driverTemp")) && was.get("fan").equals(now.get("fan")), "undo by part: the temperature goes back by the first try, the fan by the second: " + now);
    }

    static void tick(Profile p, Setting s, Map<String, Object> cfg) {
        Profile.Entry e = p.entry(s.key);
        e.ticked = true;
        e.config = new java.util.LinkedHashMap<>(cfg);
    }

    public static void main(String[] args) throws Exception {
        com.chrisfriday.driverprofiles.profiles.TestLang.en();
        seatByWeather();
        slowCar();
        undoByPart();

        // a load with the car ready: one attempt, records and effects in order, nothing scheduled
        Fixture f = new Fixture();
        f.alex.phoneMac = "AA:BB"; f.alex.phoneConnect = true;
        ProfileLoader.Result r = f.load(f.alex, true);
        check(r.applied.contains(Setting.DRIVE_MODE), "ready car: the settings are applied");
        check(f.alex.id.equals(f.history.activeId()), "ready car: Alex is the loaded profile");
        check(f.fx.order.equals(Arrays.asList("changed", "pickers", "phone:Alex")), "ready car: the screens, then the pickers, then the phone, in that order: " + f.fx.order);
        check(f.sched.pending() == 0, "ready car: no second try is scheduled");
        check(f.flow.latest() == r, "ready car: the result is the latest load");

        // no phone to prefer: no phone effect
        Fixture np = new Fixture();
        np.load(np.sam, true);
        check(np.fx.order.equals(Arrays.asList("changed", "pickers")), "no phone on the profile: no phone effect: " + np.fx.order);
        Fixture off = new Fixture();
        off.alex.phoneMac = "AA:BB"; off.alex.phoneConnect = false; off.alex.phoneCarPlay = false;
        off.load(off.alex, true);
        check(!off.fx.order.contains("phone:Alex"), "phone connect and CarPlay switched off: no phone effect");
        Fixture cpOnly = new Fixture();
        cpOnly.alex.phoneMac = "AA:BB"; cpOnly.alex.phoneConnect = false;
        cpOnly.load(cpOnly.alex, true);
        check(cpOnly.fx.order.contains("phone:Alex"), "only CarPlay switched on: the phone effect still runs");

        // a newer choice overtakes the phone step, so two loads do not pull CarPlay between two phones
        Fixture newer = new Fixture();
        newer.alex.phoneMac = "AA:BB";
        ProfileLoader.Result mine = newer.load(newer.alex, true);
        java.util.function.BooleanSupplier mineWanted = newer.fx.phoneWanted;
        check(mineWanted.getAsBoolean(), "the latest load's phone step is wanted");
        newer.load(newer.sam, true);
        check(!mineWanted.getAsBoolean(), "a newer load, even with no phone, overtakes it");
        newer.load(newer.alex, true);
        java.util.function.BooleanSupplier secondWanted = newer.fx.phoneWanted;
        newer.flow.nobody();
        check(!secondWanted.getAsBoolean(), "Guest overtakes it");
        ProfileLoader.Result again = newer.load(newer.alex, true);
        java.util.function.BooleanSupplier thirdWanted = newer.fx.phoneWanted;
        newer.flow.undo(again);
        check(!thirdWanted.getAsBoolean(), "Undo overtakes it");

        // the car connects late (at 5 s): the load is made again once, with the same movement answer, and adds no effects
        Fixture late = new Fixture();
        late.car.setReady(false);
        late.alex.phoneMac = "AA:BB";
        ProfileLoader.Result first = late.load(late.alex, false);
        check(late.sched.pending() == 1, "late car: a second try is scheduled");
        late.sched.advance(5_000);
        check(late.flow.latest() == first, "late car: still not ready at 5 s, nothing re-applied");
        late.car.setReady(true);
        late.sched.advance(400);
        ProfileLoader.Result second = late.flow.latest();
        check(second != first && second.profileId.equals(late.alex.id), "late car: ready at 5 s, the load is made again");
        check(first.movementSkipped.contains(Setting.SEAT_POSITION) && second.movementSkipped.contains(Setting.SEAT_POSITION),
                "late car: movement stays off on both tries");
        check(late.fx.order.equals(Arrays.asList("changed", "pickers", "phone:Alex")), "late car: the second try adds no effects: " + late.fx.order);
        check(late.sched.pending() == 0, "late car: nothing left scheduled");

        // the car never connects: one attempt, a note in the log, and the tries stop at 20 s
        Fixture never = new Fixture();
        never.car.setReady(false);
        ProfileLoader.Result only = never.load(never.alex, true);
        never.sched.advance(19_000);
        check(never.sched.pending() == 1 && never.fx.logs.isEmpty(), "never connects: still trying before 20 s");
        never.sched.advance(2_000);
        check(never.flow.latest() == only && never.sched.pending() == 0, "never connects: one attempt, and the tries have stopped");
        check(never.fx.logs.size() == 1 && never.fx.logs.get(0).contains("never connected"), "never connects: one line in the log: " + never.fx.logs);

        // another driver loaded in between: no second try for the first
        Fixture other = new Fixture();
        other.car.setReady(false);
        other.load(other.alex, true);
        other.load(other.sam, true);
        other.car.setReady(true);
        other.sched.advance(1_000);
        check(other.sam.id.equals(other.history.activeId()) && other.flow.latest().profileId.equals(other.sam.id),
                "other driver in between: Sam is still the loaded one and the latest load");
        check(other.sched.pending() == 0, "other driver in between: Alex's second try is gone");

        // the same profile loaded twice does not try twice
        Fixture twice = new Fixture();
        twice.car.setReady(false);
        twice.load(twice.alex, true);
        twice.load(twice.alex, true);
        twice.car.setReady(true);
        twice.sched.advance(400);
        check(twice.sched.pending() == 0 && twice.flow.latest().profileId.equals(twice.alex.id), "same profile twice: the first load's second try is cancelled");

        // an edit made while waiting is applied by the second try (the profile is read again)
        Fixture edit = new Fixture();
        edit.car.setReady(false);
        edit.load(edit.alex, true);
        Profile edited = edit.store.get(edit.alex.id);
        tick(edited, Setting.DRIVE_MODE, m("mode", "sport"));
        edit.store.save(edited);
        edit.car.setReady(true);
        edit.sched.advance(400);
        check("sport".equals(edit.car.capability(Setting.DRIVE_MODE).read().get("mode")), "edit while waiting: the second try applies the edited profile");

        // undo: reverts, and the records go back too
        Fixture u = new Fixture();
        u.load(u.alex, true);
        ProfileLoader.Result ra = u.flow.latest();
        u.sched.advance(100);
        u.load(u.sam, true);
        ProfileLoader.Result rs = u.flow.latest();
        u.fx.order.clear();
        check(u.flow.undo(rs), "undo: reverts the latest load");
        check(u.fx.order.equals(Arrays.asList("changed")) && u.alex.id.equals(u.history.activeId()),
                "undo: the screens are told, the pickers are not, and Alex is the loaded profile again: " + u.fx.order);

        // undo of a load that is no longer the latest: the car is reverted, the records and effects are left alone
        Fixture stale = new Fixture();
        stale.load(stale.alex, true);
        ProfileLoader.Result r1 = stale.flow.latest();
        stale.sched.advance(100);
        stale.load(stale.sam, true);
        stale.fx.order.clear();
        stale.flow.undo(r1);
        check(stale.sam.id.equals(stale.history.activeId()) && stale.fx.order.isEmpty(),
                "stale undo: Sam stays the loaded profile and no effects run: " + stale.fx.order);

        // undo after the second try: the first result still counts as the latest load
        Fixture after = new Fixture();
        after.car.setReady(false);
        ProfileLoader.Result firstTry = after.load(after.alex, true);
        after.sched.advance(1_000);
        after.car.setReady(true);
        after.sched.advance(400);
        check(after.flow.latest() != firstTry, "undo after retry: the second try ran");
        after.fx.order.clear();
        after.flow.undo(firstTry);
        check(after.fx.order.equals(Arrays.asList("changed")) && after.history.activeId() == null,
                "undo after retry: undoing the first result still puts the records back: " + after.fx.order + " active=" + after.history.activeId());

        // undo after the second try, on either result: everything goes back to before the first try, and no queued movement is left
        for (boolean onFirst : new boolean[]{true, false}) {
            String on = onFirst ? "undo on the first try" : "undo on the second try";
            Fixture both = new Fixture();
            Object was = both.car.capability(Setting.DRIVE_MODE).read().get("mode");
            both.car.setGear(CarState.Gear.D, 40);   // moving: the seat is queued
            both.car.setReady(false);
            ProfileLoader.Result one = both.load(both.alex, true);
            both.car.setReady(true);
            both.sched.advance(400);
            ProfileLoader.Result two = both.flow.latest();
            check(two != one && !"eco".equals(was) && "eco".equals(two.snapshot.get(Setting.DRIVE_MODE).get("mode"))
                    && both.loader.queued().contains(Setting.SEAT_POSITION), on + ": the second try read what the first had written, and queued the seat");
            check(both.flow.undo(onFirst ? one : two) && was.equals(both.car.capability(Setting.DRIVE_MODE).read().get("mode")),
                    on + ": the drive mode is back to what it was before the load");
            check(both.loader.queued().isEmpty() && one.undone && two.undone, on + ": nothing is left queued, and both tries count as undone");
        }

        // automatic HUD brightness: a Profile with the HUD unticked does not leave it running, and Undo brings it back
        Fixture hud = new Fixture();
        hud.fx.hudAuto = true;
        ProfileLoader.Result h = hud.load(hud.alex, true);
        check(!hud.fx.hudAuto, "HUD unticked: automatic brightness is switched off by the load");
        check(hud.flow.undo(h) && hud.fx.hudAuto && hud.fx.resumed == 1, "HUD unticked: Undo switches it on again");
        Fixture ticked = new Fixture();
        tick(ticked.alex, Setting.HUD, m("brightness", 5, "autoBrightness", true));
        ticked.fx.hudAuto = true;
        ticked.load(ticked.alex, true);
        check(ticked.fx.hudAuto, "HUD ticked with the switch saved: the load leaves it to the Profile's own values");
        Fixture older9 = new Fixture();
        tick(older9.alex, Setting.HUD, m("brightness", 5));
        older9.fx.hudAuto = true;
        ProfileLoader.Result no = older9.load(older9.alex, true);
        check(!older9.fx.hudAuto, "HUD ticked but saved without the switch: switched off, as the editor shows it");
        check(older9.flow.undo(no) && older9.fx.hudAuto, "...and Undo switches it on again");
        Fixture guest = new Fixture();
        guest.load(guest.alex, true);
        guest.fx.hudAuto = true;
        guest.flow.nobody();
        check(!guest.fx.hudAuto, "nobody loaded (Guest, or the driver deleted): automatic brightness is switched off");
        Fixture guestUndo = new Fixture();
        guestUndo.fx.hudAuto = true;
        ProfileLoader.Result before = guestUndo.load(guestUndo.alex, true);
        guestUndo.flow.nobody();
        guestUndo.flow.undo(before);
        check(!guestUndo.fx.hudAuto && guestUndo.fx.resumed == 0, "nobody loaded: undoing the load before does not start it again");
        Fixture guestWait = new Fixture();
        guestWait.car.setReady(false);
        ProfileLoader.Result waiting = guestWait.load(guestWait.alex, true);
        guestWait.flow.nobody();
        guestWait.car.setReady(true);
        guestWait.sched.advance(1_000);
        check(guestWait.flow.latest() == waiting && guestWait.sched.pending() == 0, "nobody loaded: a waiting second try is cancelled");
        Fixture offAlready = new Fixture();
        offAlready.flow.undo(offAlready.load(offAlready.alex, true));
        check(!offAlready.fx.hudAuto && offAlready.fx.resumed == 0, "automatic brightness off already: Undo does not switch it on");
        Fixture older = new Fixture();
        older.fx.hudAuto = true;
        ProfileLoader.Result o1 = older.load(older.alex, true);
        older.sched.advance(100);
        older.load(older.sam, true);
        older.flow.undo(o1);
        check(!older.fx.hudAuto && older.fx.resumed == 0, "undo of an older load does not switch it on over a newer one");
        Fixture slow = new Fixture();
        slow.fx.hudAuto = true;
        slow.car.setReady(false);
        slow.load(slow.alex, true);
        slow.car.setReady(true);
        slow.sched.advance(400);
        check(slow.flow.undo(slow.flow.latest()) && slow.fx.hudAuto, "late car: Undo after the second try still switches it on again");

        // a Load reads the Profile as stored now, not a copy the caller was holding
        Fixture fresh = new Fixture();
        Profile saved = fresh.store.get(fresh.alex.id);
        tick(saved, Setting.DRIVE_MODE, m("mode", "sport"));
        fresh.store.save(saved);
        fresh.flow.load(fresh.alex.id, true);   // fresh.alex still says eco
        check("sport".equals(fresh.car.capability(Setting.DRIVE_MODE).read().get("mode")), "by id: the Profile is applied as saved");

        // a driver deleted since a picker was drawn: nothing happens at all
        Fixture gone = new Fixture();
        gone.flow.load(gone.alex.id, true);
        gone.store.delete(gone.sam.id);
        Object mode = gone.car.capability(Setting.DRIVE_MODE).read().get("mode");
        gone.fx.order.clear();
        check(gone.flow.load(gone.sam.id, true) == null && gone.flow.load(null, true) == null, "deleted driver: no load, and no result");
        check(gone.fx.order.isEmpty() && gone.alex.id.equals(gone.history.activeId())
                && mode.equals(gone.car.capability(Setting.DRIVE_MODE).read().get("mode")), "deleted driver: the car, the records and the screens are untouched");

        // Guest: nobody is recorded as loaded, the screens and pickers are told, and nothing of the last driver is left to move
        Fixture visit = new Fixture();
        visit.car.setGear(CarState.Gear.D, 40);
        visit.flow.load(visit.alex.id, true);
        check(visit.loader.queued().contains(Setting.SEAT_POSITION), "guest: (the seat is waiting for Park)");
        Object seat = visit.car.capability(Setting.SEAT_POSITION).read().get("horizontal");
        visit.fx.order.clear();
        visit.sched.advance(100);
        visit.flow.nobody();
        check(visit.history.activeId() == null && visit.history.activeAt() == visit.sched.now() && visit.fx.order.equals(Arrays.asList("changed", "pickers")),
                "guest: nobody is loaded, and the screens and pickers are told: " + visit.fx.order);
        visit.car.setGear(CarState.Gear.P, 0);
        visit.loader.tick(visit.sched.now() + 1_000);
        check(visit.loader.queued().isEmpty() && seat.equals(visit.car.capability(Setting.SEAT_POSITION).read().get("horizontal")),
                "guest: parking afterwards moves nothing");
        check(visit.loader.notAppliedNotice(visit.alex.id) != null, "guest: that driver's page says what was not applied");

        // Guest silences the last load's late problems, and leaves its Undo working
        Fixture quiet = new Fixture();
        List<ProfileLoader.Result> told = new ArrayList<>();
        quiet.loader.onLateProblem(told::add);
        Object original = quiet.car.capability(Setting.DRIVE_MODE).read().get("mode");
        ProfileLoader.Result q = quiet.flow.load(quiet.alex.id, true);
        quiet.loader.lateMismatch(Setting.DRIVE_MODE, "Not kept.");
        check(told.size() == 1, "late problem: announced while the driver is loaded");
        quiet.flow.nobody();
        quiet.loader.lateMismatch(Setting.DRIVE_MODE, "Not kept.");
        check(told.size() == 1, "late problem: not announced after Guest");
        check(quiet.flow.undo(q) && original.equals(quiet.car.capability(Setting.DRIVE_MODE).read().get("mode")) && quiet.history.activeId() == null,
                "undo after Guest: the car goes back, and nobody stays loaded");
        quiet.flow.load(quiet.sam.id, true);
        quiet.loader.lateMismatch(Setting.DRIVE_MODE, "Not kept.");
        check(told.size() == 2, "late problem: the next load's are announced again");

        // undo while the second try is still waiting: it must not re-apply what was just undone
        Fixture cancel = new Fixture();
        cancel.car.setReady(false);
        ProfileLoader.Result c1 = cancel.load(cancel.alex, true);
        cancel.flow.undo(c1);
        cancel.car.setReady(true);
        cancel.sched.advance(1_000);
        check(cancel.flow.latest() == c1 && cancel.sched.pending() == 0, "undo while waiting: the second try is cancelled");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
