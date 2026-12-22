package com.chrisfriday.driverprofiles.profiles;

import java.util.LinkedHashMap;
import java.util.Map;

/** The car turns recirculation on when parked if "Auto Internal Circulation upon Parking" is on: that is not the driver's change. */
public class ParkRecirculationTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }

    static Map<String, Object> climate(boolean recirc, int fan) {
        return m("driverTemp", 22, "passengerTemp", 22, "sync", Boolean.TRUE, "fan", fan, "distribution", "face", "ac", Boolean.TRUE, "recirculation", recirc, "auto", Boolean.FALSE);
    }

    static FakeCarBackend car(boolean parkingRecirc, boolean carRecirc, int fan) throws Exception {
        FakeCarBackend car = new FakeCarBackend();
        car.capability(Setting.AC_EXTRAS).write(m("purification", Boolean.FALSE, "parkingRecirculation", parkingRecirc, "callFanReduction", Boolean.FALSE));
        car.capability(Setting.CLIMATE).write(climate(carRecirc, fan));
        return car;
    }

    static Profile profile() {
        Profile p = new Profile();
        p.id = "a"; p.name = "A"; p.offerSaveChanges = true;
        Profile.Entry e = new Profile.Entry(true, climate(false, 3));
        p.settings.put(Setting.CLIMATE.key, e);
        return p;
    }

    static final CarState PARKED = new CarState(CarState.Gear.P, 0, CarState.Power.ON, false, false, null);

    public static void main(String[] a) throws Exception {
        Profile p = profile();
        FakeCarBackend on = car(true, true, 3);
        check(ChangeDetector.parkingRecirculationOn(on), "park recirculation: the car's setting reads as on");
        check(new ChangeDetector().check(p, PARKED, false, ChangeDetector.readings(p, on)) == null,
                "park recirculation: with the setting on, the car's own recirculation at Park is not offered");

        FakeCarBackend withFan = car(true, true, 5);
        ChangeDetector.Prompt pr = new ChangeDetector().check(p, PARKED, false, ChangeDetector.readings(p, withFan));
        check(pr != null && pr.changes.size() == 1 && Integer.valueOf(5).equals(pr.changes.get(0).current.get("fan"))
                        && Boolean.FALSE.equals(pr.changes.get(0).current.get("recirculation")),
                "park recirculation: a real change (the fan) is still offered, and the recirculation in it stays as saved");

        FakeCarBackend off = car(false, true, 3);
        pr = new ChangeDetector().check(p, PARKED, false, ChangeDetector.readings(p, off));
        check(pr != null && Boolean.TRUE.equals(pr.changes.get(0).current.get("recirculation")),
                "park recirculation: with the setting off, a recirculation change is the driver's and is offered");

        FakeCarBackend none = car(true, true, 3);
        none.support(Setting.AC_EXTRAS, false);
        check(new ChangeDetector().check(p, PARKED, false, ChangeDetector.readings(p, none)) != null,
                "park recirculation: a car without the setting compares as usual");

        // the car only ever turns it on: found off, it was the driver
        Profile saved = profile();
        saved.entry(Setting.CLIMATE.key).config.put("recirculation", Boolean.TRUE);
        pr = new ChangeDetector().check(saved, PARKED, false, ChangeDetector.readings(saved, car(true, false, 3)));
        check(pr != null && Boolean.FALSE.equals(pr.changes.get(0).current.get("recirculation")), "park recirculation: turning it off is the driver's change and is offered");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
