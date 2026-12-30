package com.chrisfriday.driverprofiles;

import android.app.Application;
import android.util.Log;

/**
 * Runs whenever the app's process starts, whatever started it (the boot receiver, the revive hook, the
 * service, a fake-car event, the launcher). Start-up detection is set up here so it is listening before
 * any screen exists (spec 8.2).
 */
public class App extends Application {
    /** The app follows the car's language until the driver picks one, and a profile can change the car's while the app runs. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        LangLoader.init(this);
    }

    @Override public void onCreate() {
        super.onCreate();
        LangLoader.init(this);
        try {
            Cars.startup(this);
            Theme.refresh(this);
            HomeCard.refresh(this);   // also after the car force-stopped the app, which cancels the card's taps
            BtWatcher.start(this);
        } catch (RuntimeException e) {
            Log.w(Cars.TAG, "start-up detection couldn't start: " + e);
        }
    }
}
