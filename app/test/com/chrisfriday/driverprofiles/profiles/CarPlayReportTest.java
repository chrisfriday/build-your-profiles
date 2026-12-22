package com.chrisfriday.driverprofiles.profiles;

import java.util.Arrays;
import java.util.Collections;

/** The CarPlay section of the Car report. Run from app/ by test/run.sh. */
public class CarPlayReportTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

    public static void main(String[] a) {
        String none = CarPlayReport.section(false, Collections.<CarPlayReport.Row>emptyList(), null, 10);
        check(none.contains("NOT passed"), "a check that has not passed is said, with what it means");
        check(none.contains("nothing recorded yet"), "no log says so");
        String ok = CarPlayReport.section(true, Arrays.asList(new CarPlayReport.Row(true, true, true), new CarPlayReport.Row(false, true, false)), "a\nb\nc\nd", 2);
        check(ok.contains("check at the car  passed") && !ok.contains("NOT passed"), "a passed check is said");
        check(ok.contains("profile 1  phone chosen, connect yes, move CarPlay yes"), "profile 1 is numbered and described");
        check(ok.contains("profile 2  phone none, connect yes, move CarPlay no"), "profile 2 has no phone");
        check(ok.contains("last 2 of 4 lines") && ok.contains("    c\n") && ok.contains("    d\n") && !ok.contains("    b\n"), "only the last lines of the log are kept");
        check(CarPlayReport.section(true, Collections.<CarPlayReport.Row>emptyList(), "  \n", 5).contains("nothing recorded yet"), "a blank log counts as empty");
        System.out.println(fails == 0 ? "CarPlayReportTest: ALL PASS" : "CarPlayReportTest: " + fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
