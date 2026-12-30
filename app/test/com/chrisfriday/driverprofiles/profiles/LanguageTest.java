package com.chrisfriday.driverprofiles.profiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Mac-side tests for the car's language in a profile: the words and numbers, that it waits for Park, and that nothing takes it for the driver's doing. Run by test/run.sh. */
public class LanguageTest {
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

    /** The fake car with a language that remembers what it was sent. */
    static final class Rig {
        final FakeCarBackend fake = new FakeCarBackend();
        final List<Object> sent = new ArrayList<>();
        String now = "en_US";
        List<String> offers = Arrays.asList("en_AU", "en_US", "de", "th");
        final CarBackend.Capability cap = new CarBackend.Capability() {
            public Setting setting() { return Setting.LANGUAGE; }
            public boolean isSupported() { return true; }
            public Map<String, Object> read() { return m("language", now); }
            public void write(Map<String, Object> v) { sent.add(v.get("language")); now = (String) v.get("language"); }
            public List<String> choices(String f) { return offers; }
            public void addListener(CarBackend.SettingListener l) { }
            public void removeListener(CarBackend.SettingListener l) { }
        };
        final CarBackend car = (CarBackend) java.lang.reflect.Proxy.newProxyInstance(CarBackend.class.getClassLoader(), new Class<?>[]{CarBackend.class}, (proxy, method, args) -> {
            if (method.getName().equals("capability") && args[0] == Setting.LANGUAGE) return cap;
            if (method.getName().equals("freshState")) return fake.state();
            try { return method.invoke(fake, args); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
        });
        final ProfileLoader loader = new ProfileLoader(car);
        final Profile p = new Profile();
        Rig() {
            fake.setPower(CarState.Power.ON);
            p.id = "a"; p.name = "A";
            p.settings.put(Setting.LANGUAGE.key, new Profile.Entry(true, m("language", "th")));
        }
        Rig seat() { p.settings.put(Setting.SEAT_POSITION.key, new Profile.Entry(true, Setting.SEAT_POSITION.defaults())); return this; }
        void drive() { fake.setGear(CarState.Gear.D, 30); }
        void park() { fake.setGear(CarState.Gear.P, 0); }
        /** What the driver would be asked about, as StartupController puts it together. */
        ChangeDetector.Prompt asked() {
            Map<Setting, Map<String, Object>> r = ChangeDetector.readings(p, car);
            ChangeDetector.leaveUnfinished(p, r, loader.leftShort(p.id));
            return new ChangeDetector().check(p, car.state(), !loader.queued().isEmpty(), r);
        }
    }

    static void words() {
        Set<Integer> numbers = new HashSet<>();
        boolean both = true;
        for (String c : CarLanguages.codes()) { numbers.add(CarLanguages.number(c)); both &= c.equals(CarLanguages.code(CarLanguages.number(c))); }
        check(CarLanguages.codes().length == 40 && numbers.size() == 40 && Collections.min(numbers) == 1 && Collections.max(numbers) == 40 && both, "languages: forty, each with a number of its own from 1 to 40, both ways");
        check(CarLanguages.number("th") == 16 && CarLanguages.number("en_US") == 3 && CarLanguages.number("en_AU") == 33 && CarLanguages.number("xx") == -1 && CarLanguages.number(null) == -1, "languages: the car's numbers for Thai and the two Englishes, none for an unknown one");
        check("zh_CN".equals(CarLanguages.ofLocale("zh_CN_#Hans")) && "th".equals(CarLanguages.ofLocale("th")) && CarLanguages.ofLocale("en_GB") == null && CarLanguages.ofLocale(null) == null, "languages: Android's own spelling is understood, and a language the car's page lacks is not guessed at");
        for (String c : CarLanguages.codes()) if (!c.equals(CarLanguages.ofLocale(java.util.Locale.forLanguageTag(CarLanguages.tag(c)).toString())) && !c.equals("iw") && !c.equals("in")) check(false, "languages: " + c + " comes back from Android as itself");
        // a Sealion 7 Premium's own list
        List<String> on = CarLanguages.offered("zh_CN,zh_HK,en_US,es,es_LA,pt_PT,pt_BR,ja,fr,de,it,nl,th,sv,nb,fi,da,hu,cs,pl,ms_MY,el,ru,uz_UZ,tr,in,ko,hi,sk,vi,fr_CA,en_AU,ca,hr,ro,uk,kk,bg");
        check(on.size() == 38 && on.contains("th") && !on.contains("ar") && !on.contains("iw"), "languages: what the car lists is offered, and nothing else");
        check(CarLanguages.offered(null).isEmpty() && CarLanguages.offered("").isEmpty() && CarLanguages.offered("en_US,tlh").equals(Arrays.asList("en_US")), "languages: no list, or one with a language nobody knows");
        check(CarLanguages.asianKeyboard("zh_CN") && !CarLanguages.asianKeyboard("th"), "languages: the keyboard follows as on the car's page");
        check(CarLanguages.toTry("en_US", on).equals(Arrays.asList("th")) && CarLanguages.toTry("th", on).equals(Arrays.asList("de")) && CarLanguages.toTry("en_US", Arrays.asList("en_US", "fr")).equals(Arrays.asList("fr"))
                && CarLanguages.toTry("en_US", Arrays.asList("en_US")).isEmpty(), "languages: a check tries one other language the car has");
    }

    public static void main(String[] args) throws Exception {
        TestLang.en();
        words();

        Rig r = new Rig().seat(); r.park();
        ProfileLoader.Result l = r.loader.load(r.p, 1000, true);
        check(r.sent.equals(Arrays.asList("th")) && l.applied.contains(Setting.LANGUAGE) && l.queued.isEmpty() && l.mismatches.isEmpty(), "in Park: changed at once: " + r.sent + l.mismatches);
        check(l.applied.indexOf(Setting.LANGUAGE) == 0, "in Park: before the seat starts");
        check(r.loader.undo(l, 2000).contains(Setting.LANGUAGE) && r.now.equals("en_US"), "undo in Park: the old language comes back");

        r = new Rig(); r.park(); r.now = "th";
        l = r.loader.load(r.p, 1000, true);
        check(r.sent.isEmpty() && l.applied.contains(Setting.LANGUAGE), "already right: nothing is sent");
        r.drive();
        l = r.loader.load(r.p, 1000, true);
        check(r.sent.isEmpty() && l.queued.isEmpty(), "already right while driving: nothing waits for Park");

        r = new Rig(); r.drive();
        l = r.loader.load(r.p, 1000, true);
        check(r.sent.isEmpty() && l.queued.contains(Setting.LANGUAGE), "driving: not changed, waits for Park");
        check(LoadedBubble.details(l).toString().contains("Waiting for Park: Car language.") && r.loader.queued().equals(Arrays.asList(Setting.LANGUAGE)), "driving: ...and is said to wait");
        r.loader.tick(5000);
        check(r.sent.isEmpty(), "driving: a tick on the road changes nothing");
        r.park();
        check(r.asked() == null, "parked, not changed yet: no question about it");
        r.loader.tick(9000);
        check(r.sent.equals(Arrays.asList("th")) && r.asked() == null, "parked: changed then, and no question about it");

        r = new Rig(); r.drive();
        r.loader.load(r.p, 1000, true);
        r.park();
        r.loader.tick(1000 + ProfileLoader.QUEUE_TTL_MS + 1);
        check(r.sent.isEmpty() && r.asked() == null, "a long drive: dropped, and the language left as it was is not offered for saving");
        check("Car language not applied".equals(r.loader.notAppliedNotice("a")), "a long drive: the profile says so: " + r.loader.notAppliedNotice("a"));
        r.now = "de";
        check(r.asked() != null, "...but a language the driver picks since is");

        r = new Rig().seat(); r.park(); r.fake.setDoor(true);
        r.loader.load(r.p, 1000, true);
        check(r.sent.equals(Arrays.asList("th")) && r.loader.queued().equals(Arrays.asList(Setting.SEAT_POSITION)), "driver's door open: the language is changed, the seat waits");

        r = new Rig().seat(); r.park();
        l = r.loader.load(r.p, 1000, false);
        check(r.sent.equals(Arrays.asList("th")) && l.movementSkipped.equals(Arrays.asList(Setting.SEAT_POSITION)), "a load that may not move the seat still changes the language");

        r = new Rig(); r.park();
        l = r.loader.load(r.p, 1000, true);
        r.drive();
        r.loader.undo(l, 2000);
        check(r.now.equals("th"), "undo while driving: the language is left alone");

        r = new Rig(); r.drive();
        r.loader.load(r.p, 1000, true);
        r.loader.onPowerOff(); r.park(); r.loader.tick(2000);
        check(r.sent.isEmpty(), "switched off before Park: dropped");

        // Check settings: one other language and back, and only in Park
        ValidationWriteTest.Bench b = new ValidationWriteTest.Bench();
        r = new Rig();
        b.raw.put(Setting.LANGUAGE, r.cap);
        final Rig rig = r;
        CheckRunTest.Owner o = new CheckRunTest.Owner(r.cap, "language") {
            @Override public void waiting(CheckRun.Wait what, List<CheckRun.Row> rows) {
                if (what == CheckRun.Wait.CHANGE) rig.now = "en_AU";
                if (what == CheckRun.Wait.RETURN) rig.now = "en_US";
            }
        };
        CheckRun.Result c = CheckRunTest.check(b, o, new ArrayList<>()).run(Collections.singletonList(new CheckRun.Subject(Setting.LANGUAGE, "language", r.cap, false))).get(0);
        check(c.outcome == CheckRun.Outcome.PASSED && r.sent.equals(Arrays.asList("th", "en_US")), "check: Thai and back, passed: " + c.outcome + r.sent + " " + c.note);

        r = new Rig(); r.drive();
        ValidationStore st = new ValidationStore(null);
        st.mark(Setting.LANGUAGE, "language", ValidationStore.State.READ_OK, "exact", 0, "", 0L);
        ValidationWrite w = ValidationWrite.begin(r.loader, r.cap, st, Setting.LANGUAGE, "language");
        ValidationWrite.Sent s = w.send("th", 1000);
        r.park(); r.loader.tick(2000);
        check(s.held != null && s.held.contains("Park") && r.sent.isEmpty(), "check while driving: held, and nothing is left waiting: " + s.held);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
