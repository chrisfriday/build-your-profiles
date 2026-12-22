package com.chrisfriday.driverprofiles.profiles;

import java.util.ArrayList;
import java.util.List;

/** What the car does to the floating picker. Run from app/ by test/run.sh. */
public class StartupPickerRuleTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        List<String> got = new ArrayList<>();
        StartupPickerRule r = new StartupPickerRule(aside -> got.add(aside ? "aside" : "shown"), got::add);

        r.onGear(CarState.Gear.D, 40);
        r.onGear(CarState.Gear.N, 0);
        r.onGear(CarState.Gear.P, 0);
        r.onSpecialMode(SpecialMode.CAMPING, true);
        r.onPower(CarState.Power.ACC);
        check(got.equals(java.util.Arrays.asList("shown", "shown", "shown")), "driving, neutral, Park, a mode: the picker stays up: " + got);
        got.clear();
        r.onGear(CarState.Gear.R, 0);
        r.onGear(CarState.Gear.D, 0);
        check(got.equals(java.util.Arrays.asList("aside", "shown")), "Reverse: it steps aside for the camera and comes back: " + got);
        got.clear();
        r.onPower(CarState.Power.OFF);
        check(got.equals(java.util.Arrays.asList("car off")), "switching off removes it: " + got);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
