package com.chrisfriday.driverprofiles.profiles;

import java.util.LinkedHashMap;
import java.util.Map;

/** Automatic Driver Seat advice: asked only when it is on and the car can restore a seat position, and turning it off leaves its distances alone. */
public class AutoSeatAdviceTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }

    public static void main(String[] a) throws Exception {
        FakeCarBackend car = new FakeCarBackend();
        car.capability(Setting.EASY_ENTRY).write(m("on", Boolean.TRUE, "entryDistance", 40, "exitDistance", 60));
        check(AutoSeatAdvice.applies(car), "auto seat: a car with both settings carries the note");
        check(AutoSeatAdvice.advise(car, new Profile()), "auto seat: on, so the driver is asked");
        check(AutoSeatAdvice.turnOff(car), "auto seat: the car takes it off");
        Map<String, Object> now = car.capability(Setting.EASY_ENTRY).read();
        check(Boolean.FALSE.equals(now.get("on")) && Integer.valueOf(40).equals(now.get("entryDistance")) && Integer.valueOf(60).equals(now.get("exitDistance")),
                "auto seat: off, and its entry and exit distances are as they were: " + now);
        check(!AutoSeatAdvice.advise(car, new Profile()), "auto seat: already off, so nobody is asked");

        FakeCarBackend noEasy = new FakeCarBackend();
        noEasy.support(Setting.EASY_ENTRY, false);
        check(!AutoSeatAdvice.advise(noEasy, new Profile()) && !AutoSeatAdvice.applies(noEasy), "auto seat: a car without it is never asked and carries no note");

        FakeCarBackend noSeat = new FakeCarBackend();
        noSeat.capability(Setting.EASY_ENTRY).write(m("on", Boolean.TRUE, "entryDistance", 40, "exitDistance", 60));
        noSeat.support(Setting.SEAT_POSITION, false);
        check(!AutoSeatAdvice.advise(noSeat, new Profile()), "auto seat: a car that cannot restore a seat position is not asked");

        // a profile that has it ticked on would switch it on again at its next load
        Profile p = new Profile();
        p.settings.put(Setting.EASY_ENTRY.key, new Profile.Entry(true, m("on", Boolean.TRUE, "entryDistance", 40, "exitDistance", 60)));
        check(AutoSeatAdvice.advise(car, p), "auto seat: off in the car, but the profile would switch it on: asked");
        AutoSeatAdvice.keepOff(p);
        AutoSeatAdvice.turnOff(car);
        p.id = "a"; p.name = "A";
        new ProfileLoader(car).load(p, 0);
        check(Boolean.FALSE.equals(car.capability(Setting.EASY_ENTRY).read().get("on")), "auto seat: still off after the profile's next load");
        check(p.ticked(Setting.EASY_ENTRY.key) && Integer.valueOf(40).equals(p.entry(Setting.EASY_ENTRY.key).config.get("entryDistance")), "auto seat: its tick and distances stay");
        check(!AutoSeatAdvice.advise(car, p), "auto seat: and nobody is asked again");
        Profile leaves = new Profile();
        leaves.settings.put(Setting.EASY_ENTRY.key, new Profile.Entry(false, m("on", Boolean.TRUE)));
        AutoSeatAdvice.keepOff(leaves);
        check(!AutoSeatAdvice.advise(car, leaves) && Boolean.TRUE.equals(leaves.entry(Setting.EASY_ENTRY.key).config.get("on")), "auto seat: a profile that does not tick it is not asked about or changed");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
