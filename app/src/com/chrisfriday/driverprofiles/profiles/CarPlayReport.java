package com.chrisfriday.driverprofiles.profiles;

import java.util.List;

/**
 * The CarPlay part of the Car report: whether the check at the car has passed, what each profile asks for, and the last lines of the CarPlay log.
 * It exists so a CarPlay move that did not happen can be read from the car's own screen, without a computer. Phones and drivers only as numbers:
 * no name, no address. Pure Java.
 */
public final class CarPlayReport {
    /** What one profile asks for, in the order the app lists profiles. */
    public static final class Row {
        final boolean phoneChosen, connect, carPlay;
        public Row(boolean phoneChosen, boolean connect, boolean carPlay) { this.phoneChosen = phoneChosen; this.connect = connect; this.carPlay = carPlay; }
    }

    private CarPlayReport() {}

    /** @param logText the whole log file, or null when there is none; {@code lastLines} of it are kept */
    public static String section(boolean checkPassed, List<Row> profiles, String logText, int lastLines) {
        StringBuilder s = new StringBuilder("\nCarPlay:\n");
        s.append("  check at the car  ").append(checkPassed ? "passed" : "NOT passed, so a profile load leaves CarPlay alone").append('\n');
        for (int i = 0; i < profiles.size(); i++) {
            Row r = profiles.get(i);
            s.append("  profile ").append(i + 1).append("  phone ").append(r.phoneChosen ? "chosen" : "none")
                    .append(", connect ").append(yes(r.connect)).append(", move CarPlay ").append(yes(r.carPlay)).append('\n');
        }
        if (logText == null || logText.trim().isEmpty()) return s.append("  log               nothing recorded yet\n").toString();
        String[] all = logText.trim().split("\n");
        int from = Math.max(0, all.length - Math.max(1, lastLines));
        s.append("  log (last ").append(all.length - from).append(" of ").append(all.length).append(" lines)\n");
        for (int i = from; i < all.length; i++) s.append("    ").append(all[i]).append('\n');
        return s.toString();
    }

    private static String yes(boolean b) { return b ? "yes" : "no"; }
}
