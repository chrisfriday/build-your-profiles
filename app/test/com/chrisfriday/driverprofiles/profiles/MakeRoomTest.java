package com.chrisfriday.driverprofiles.profiles;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Mac-side tests for MakeRoom: when the seat goes back in Park, how far, and that nothing else takes it for the driver's doing. Run by test/run.sh. */
public class MakeRoomTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> o = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        return o;
    }

    /** A car whose seat has motors (the real Movement over a scripted seat); everything else is the fake car's. */
    static final class Rig {
        final FakeCarBackend fake = new FakeCarBackend();
        final ManualScheduler clock = new ManualScheduler(10_000);
        final MovementTest.ScriptedCar seat = new MovementTest.ScriptedCar(70, 40, 60);   // forward and up: a short driver
        final AppSettings settings = new AppSettings(new MapSettingsStore());
        final List<String> log = new ArrayList<>();
        final List<ProfileLoader.Result> announced = new ArrayList<>();
        boolean checking, refuseEasy;
        ValidationStore gate;   // not null: the app sees the seat as a release build does, only the parts this shows
        final ProfileLoader loader;
        final MakeRoom room;
        final Profile p = new Profile();
        long now = 1_000_000;

        Rig() {
            final MakeRoom[] late = new MakeRoom[1];
            final Movement mv = new Movement(Setting.SEAT_POSITION, new Movement.Car() {
                public boolean enabled() { return true; }
                public boolean connected() { return true; }
                public Boolean fitted() { return true; }
                public boolean mayRecall() { return true; }
                public float position(int i) { return seat.pos[i]; }
                public void command(int i, int v) { seat.command(i, v); }
                public void press(int i, int d) { seat.press(i, d); }
                public void jog(int i) { seat.jog(i); }
                public void recall(int slot) { seat.recall(slot); }
                public CarState freshState() { return fake.state(); }
            }, clock, new Movement.Outcomes() {
                public void moving(Setting s) { }
                public void ended(Setting s, String text, String problem) { late[0].lateMismatch(s, problem); }
            }, x -> { }, true, Movement.Axis.held("horizontal", "h"), Movement.Axis.held("backrest", "b"), Movement.Axis.held("height", "v"));
            seat.speed = 1;
            CarBackend car = (CarBackend) java.lang.reflect.Proxy.newProxyInstance(CarBackend.class.getClassLoader(), new Class<?>[]{CarBackend.class}, (proxy, method, args) -> {
                if (method.getName().equals("capability") && args[0] == Setting.SEAT_POSITION) return gate == null ? mv : new GatedCapability(mv, gate);
                if (method.getName().equals("capability") && args[0] == Setting.EASY_ENTRY && refuseEasy) return refusing(fake.capability(Setting.EASY_ENTRY));
                if (method.getName().equals("freshState")) return fake.state();
                try { return method.invoke(fake, args); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
            });
            loader = new ProfileLoader(car);
            loader.onLateProblem(announced::add);
            late[0] = room = new MakeRoom(car, settings, loader, () -> checking, log::add);
            fake.setPower(CarState.Power.ON);
            fake.addCarListener(new CarBackend.CarListener() {   // the app's order: the loader hears first
                @Override public void onGear(CarState.Gear g, int kph) { loader.tick(now); room.gear(g, kph); }
            });
            p.id = "a"; p.name = "A";
            p.settings.put(Setting.SEAT_POSITION.key, new Profile.Entry(true, m("horizontal", 70, "backrest", 40, "height", 60)));
        }

        /** The capability, with every write refused. */
        static CarBackend.Capability refusing(CarBackend.Capability real) {
            return (CarBackend.Capability) java.lang.reflect.Proxy.newProxyInstance(CarBackend.class.getClassLoader(), new Class<?>[]{CarBackend.Capability.class}, (proxy, method, args) -> {
                if (method.getName().equals("write")) throw new CarBackend.CarException("refused");
                try { return method.invoke(real, args); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
            });
        }

        void on(int back, int down) { settings.setMakeRoom(true); settings.setMakeRoomBack(back); settings.setMakeRoomDown(down); }
        void drive() { fake.setGear(CarState.Gear.D, 30); }
        void park() { fake.setGear(CarState.Gear.P, 0); }
        void run(int steps) { for (int i = 0; i < steps; i++) { clock.advance(100); seat.motorStep(); now += 100; } }
        String at() { return Math.round(seat.pos[0]) + "/" + Math.round(seat.pos[1]) + "/" + Math.round(seat.pos[2]); }
        boolean near(int h, int b, int v) { return Math.abs(seat.pos[0] - h) <= 3 && Math.abs(seat.pos[1] - b) <= 3 && Math.abs(seat.pos[2] - v) <= 3; }
        /** What parking would offer to save, as StartupController asks. */
        ChangeDetector.Prompt offer() {
            Map<Setting, Map<String, Object>> seen = new EnumMap<>(Setting.class);
            seen.put(Setting.SEAT_POSITION, m("horizontal", Math.round(seat.pos[0]), "backrest", Math.round(seat.pos[1]), "height", Math.round(seat.pos[2])));
            room.hide(p, seen);
            ChangeDetector.leaveUnfinished(p, seen, loader.leftShort(p.id));
            return new ChangeDetector().check(p, fake.state(), false, seen);
        }
    }

    public static void main(String[] args) throws Exception {
        TestLang.en();

        // the owner's choice
        AppSettings s = new AppSettings(new MapSettingsStore());
        check(!s.makeRoom() && s.makeRoomBack() == 80 && s.makeRoomDown() == 80, "off until chosen; 80 percent back and down to begin with");
        s.setMakeRoomBack(250); s.setMakeRoomDown(-5);
        check(s.makeRoomBack() == 100 && s.makeRoomDown() == 0, "the distances stay within 0 to 100");

        Rig off = new Rig();
        off.drive(); off.park(); off.run(50);
        check(off.seat.sent.isEmpty() && off.log.isEmpty(), "off: parking moves nothing and logs nothing");

        // back and down: the readings fall; the backrest is left alone
        Rig a = new Rig();
        a.on(80, 90);
        a.park(); a.run(20);
        check(a.seat.sent.isEmpty(), "an app that starts in a parked car moves nothing");
        a.drive(); a.run(5);
        check(a.seat.sent.isEmpty(), "nothing while driving");
        a.fake.setGear(CarState.Gear.P, 3); a.run(5);
        check(a.seat.sent.isEmpty(), "Park, still rolling: not yet");
        a.park(); a.run(200);
        check(a.near(20, 40, 10), "80 back and 90 down, with nobody loaded: " + a.at());
        check(!a.seat.sent.toString().contains("press 0 1") && !a.seat.sent.toString().contains("press 2 1") && !a.seat.sent.toString().contains(" 1 "), "only ever back and down: " + a.seat.sent);
        int sent = a.seat.sent.size();
        a.drive(); a.park(); a.run(50);
        check(a.seat.sent.size() == sent, "parking again moves it no further");
        a.fake.setGear(null, 0); a.run(50);
        check(a.seat.sent.size() == sent, "once for each time it is parked");

        check(MakeRoom.target(m("horizontal", 10, "height", 60), 80, 80).equals(m("height", 20)), "a seat already further back is not brought forward");
        check(MakeRoom.target(m("horizontal", 70, "height", 60), 100, 0).equals(m("horizontal", 0)), "0 leaves that part alone, 100 is all the way");
        check(MakeRoom.target(m("horizontal", 22, "height", 21), 80, 80).isEmpty(), "close enough: the motor is not woken");
        check(MakeRoom.target(m(), 80, 80).isEmpty(), "a car that gives no position: nothing to send");

        // a car that reads the reach another way than the one it was proven on: forward and back waits for the owner's own check
        java.util.Set<String> proven = new java.util.LinkedHashSet<>(java.util.Arrays.asList("body.seat|horizontal", "body.seat|backrest", "body.seat|height"));
        proven.removeAll(MovementWire.unchecked((svc, call) -> !call.equals("getDriverSeatHorizontalPosition")));
        Rig unproven = new Rig();
        unproven.gate = new ValidationStore(null, "build 1");
        unproven.gate.shipped(() -> proven);
        unproven.on(80, 80);
        unproven.drive(); unproven.park(); unproven.run(200);
        check(unproven.near(70, 40, 20) && !unproven.seat.sent.toString().contains("press 0"), "reach not checked: parking lowers the seat and leaves forward and back alone: " + unproven.at());
        unproven.p.settings.put(Setting.SEAT_POSITION.key, new Profile.Entry(true, m("horizontal", 30, "backrest", 50, "height", 60)));
        unproven.loader.load(unproven.p, unproven.now); unproven.run(200);
        check(unproven.near(70, 50, 60) && !unproven.seat.sent.toString().contains("press 0"), "...and so does a load, which still moves the backrest and the height: " + unproven.at());
        unproven.gate.mark(Setting.SEAT_POSITION, "horizontal", ValidationStore.State.VALIDATED, "within", 3, "moved from the panel at the car", 1L);
        unproven.loader.load(unproven.p, unproven.now); unproven.run(200);
        check(unproven.near(30, 50, 60), "...until the check has passed, then a load moves it: " + unproven.at());

        // the rules that hold it back
        Rig door = new Rig();
        door.on(80, 80);
        door.drive(); door.fake.setDoor(true); door.park(); door.run(20);
        check(door.seat.sent.isEmpty() && door.log.toString().contains("NOT_NOW"), "door open: nothing moves: " + door.log);
        Rig busy = new Rig();
        busy.on(80, 80); busy.checking = true;
        busy.drive(); busy.park(); busy.run(20);
        check(busy.seat.sent.isEmpty(), "left alone while settings are being checked");

        // cut short by the door, and by driving off: let go, and nobody is told
        Rig cut = new Rig();
        cut.on(80, 80);
        cut.loader.load(cut.p, cut.now); cut.run(20);
        cut.drive(); cut.park(); cut.run(15);
        cut.fake.setDoor(true); cut.run(10);
        String stopped = cut.at();
        check(cut.seat.sent.get(cut.seat.sent.size() - 1).startsWith("jog") && cut.seat.pos[0] < 65 && cut.seat.pos[0] > 25, "the door opening stops it part-way: " + stopped);
        check(cut.announced.isEmpty() && cut.loader.current().mismatches.isEmpty(), "...and it is not a problem of the Load's");
        check(cut.offer() == null, "...and the seat is not offered for saving");
        cut.fake.setDoor(false); cut.drive(); cut.run(5); cut.park();
        check(cut.offer() == null, "...nor at the next stop");

        // what the driver did on the way is still offered, as it stood on arriving
        Rig own = new Rig();
        own.on(80, 80);
        own.loader.load(own.p, own.now); own.run(20);
        own.drive(); own.seat.pos[1] = 55; own.seat.target[1] = 55;
        own.park(); own.run(10);
        ChangeDetector.Prompt pr = own.offer();
        check(pr != null && pr.changes.get(0).current.equals(m("horizontal", 70, "backrest", 55, "height", 60)), "a backrest changed on the drive is offered, with the seat as they drove it: " + (pr == null ? null : pr.changes.get(0).current));
        own.run(200);
        pr = own.offer();
        check(pr != null && pr.changes.get(0).current.get("horizontal").equals(70), "...and the same once the seat has gone back");

        // the next driver's Load takes over from a seat still on its way, and its own news reaches the driver
        Rig next = new Rig();
        next.on(100, 100);
        next.drive(); next.park(); next.run(10);
        next.loader.load(next.p, next.now); next.run(5);
        check(next.loader.moving("a", next.now), "a Load during the move has the seat");
        next.fake.setDoor(true); next.run(5);
        check(next.announced.size() == 1, "...and says so when that is cut short");
        Rig back = new Rig();
        back.on(80, 80);
        back.drive(); back.park(); back.run(200);
        back.loader.load(back.p, back.now); back.run(300);
        check(back.near(70, 40, 60) && back.offer() == null, "loading the profile brings the seat back: " + back.at());

        // a seat still waiting for Park, from a Load on the move, gives way
        Rig queued = new Rig();
        queued.on(80, 80);
        queued.p.entry(Setting.SEAT_POSITION.key).config = m("horizontal", 95, "backrest", 40, "height", 60);
        queued.drive(); queued.loader.load(queued.p, queued.now);
        check(queued.loader.queued().contains(Setting.SEAT_POSITION), "(loaded while driving: the seat waits)");
        queued.park(); queued.run(200);
        check(queued.near(20, 40, 20) && queued.loader.queued().isEmpty() && !queued.loader.moving("a", queued.now), "parking takes it back, not to the profile's position: " + queued.at());

        // switching off lets go at once: the app is stopped a moment later
        Rig power = new Rig();
        power.on(100, 100);
        power.drive(); power.park(); power.run(10);
        power.room.onPowerOff();
        int n = power.seat.sent.size();
        check(power.seat.sent.get(n - 1).startsWith("jog"), "switching off lets go of the seat's button");
        power.run(50);
        check(power.seat.sent.size() == n, "...and nothing follows");

        // the car's own Automatic Driver Seat moves the same seat: off for as long as this is on
        Rig auto = new Rig();
        CarBackend.Capability easy = auto.fake.capability(Setting.EASY_ENTRY);
        auto.p.settings.put(Setting.EASY_ENTRY.key, new Profile.Entry(true, m("on", true, "entryDistance", 50, "exitDistance", 50)));
        auto.loader.load(auto.p, auto.now); auto.run(20);
        check(AutoSeatAdvice.isOn(auto.fake), "(with the choice off, a profile switches Automatic Driver Seat on as before)");
        auto.on(80, 80);
        auto.drive(); auto.park(); auto.run(200);
        check(!AutoSeatAdvice.isOn(auto.fake) && auto.near(20, 40, 20), "on when the car is parked: it is switched off, and the seat goes back: " + auto.at());
        check(easy.read().get("entryDistance").equals(50), "...its distances stay");
        auto.loader.load(auto.p, auto.now); auto.run(300);
        check(!AutoSeatAdvice.isOn(auto.fake) && auto.loader.current().mismatches.isEmpty() && auto.loader.current().applied.contains(Setting.EASY_ENTRY), "a profile that has it on does not switch it on, and that is no problem of the Load's");
        check(Boolean.TRUE.equals(auto.p.entry(Setting.EASY_ENTRY.key).config.get("on")), "...the profile keeps its own choice");
        Map<Setting, Map<String, Object>> read = new EnumMap<>(Setting.class);
        read.put(Setting.EASY_ENTRY, easy.read());
        auto.room.hide(auto.p, read);
        check(new ChangeDetector().check(auto.p, auto.fake.state(), false, read) == null, "...and it is not offered for saving");
        Map<Setting, Map<String, Object>> far = new EnumMap<>(Setting.class);
        far.put(Setting.EASY_ENTRY, m("on", false, "entryDistance", 90, "exitDistance", 50));
        auto.room.hide(auto.p, far);
        pr = new ChangeDetector().check(auto.p, auto.fake.state(), false, far);
        check(pr != null && Boolean.TRUE.equals(pr.changes.get(0).current.get("on")), "...a distance the driver changed still is, without it");
        auto.settings.setMakeRoom(false);
        auto.loader.load(auto.p, auto.now); auto.run(20);
        check(AutoSeatAdvice.isOn(auto.fake), "with the choice off again, the profile's own is back");

        Rig stuck = new Rig();
        stuck.on(80, 80);
        stuck.fake.capability(Setting.EASY_ENTRY).write(m("on", true, "entryDistance", 50, "exitDistance", 50));
        stuck.refuseEasy = true;
        stuck.drive(); stuck.park(); stuck.run(50);
        check(stuck.seat.sent.isEmpty() && stuck.log.toString().contains("AUTO_SEAT"), "a car that will not switch it off: the seat stays where it is: " + stuck.log);

        // Try it now works before the choice is on
        Rig tryIt = new Rig();
        check(tryIt.room.now() == MakeRoom.Outcome.MOVING, "try it now: moves in Park");
        tryIt.run(200);
        check(tryIt.near(20, 40, 20) && tryIt.room.now() == MakeRoom.Outcome.ALREADY, "...and says when it is already there");
        tryIt.drive();
        check(tryIt.room.now() == MakeRoom.Outcome.NOT_NOW, "...and not while driving");
        for (MakeRoom.Outcome o : MakeRoom.Outcome.values()) check(!Lang.t("room.try." + o.name()).startsWith("room."), "words for " + o);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
