package com.chrisfriday.driverprofiles;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * startup-log.txt, beside carplay-log.txt: every sign that the car came on, what the start-up sequence did with it (checked, waited, passed over, skipped) and when the
 * picker went up and came down. It is what to read when the picker did not appear. Nothing about the driver is written.
 */
final class StartupLog {
    private StartupLog() {}

    static synchronized void write(Context c, String line) {
        File dir = c.getApplicationContext().getExternalFilesDir(null);
        if (dir == null) return;
        try (FileWriter w = new FileWriter(new File(dir, "startup-log.txt"), new File(dir, "startup-log.txt").length() < 200_000)) {   // starts over rather than growing for ever
            w.write(new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date()) + " " + line + "\n");
        } catch (IOException e) {
            Log.w(Cars.TAG, "start-up log: " + e);
        }
    }
}
