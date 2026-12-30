package com.chrisfriday.driverprofiles;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.provider.Settings;
import android.util.Log;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import com.chrisfriday.driverprofiles.profiles.CarBackend;
import com.chrisfriday.driverprofiles.profiles.CarCalls;
import com.chrisfriday.driverprofiles.profiles.CarLanguages;
import com.chrisfriday.driverprofiles.profiles.Setting;
import com.chrisfriday.driverprofiles.profiles.Wire;

import java.lang.reflect.InvocationTargetException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The car's system language, changed the way the car's own Language page does it: the car is told its number, the keyboard follows, and Android's language
 * is changed last. Android lets an app do that once it holds CHANGE_CONFIGURATION, which is granted over adb like WRITE_SECURE_SETTINGS. Every open app
 * draws itself again, so the loader only writes this in Park ({@link Setting#waitsForPark}), and the language already in use is not sent again.
 */
final class SystemLanguage implements CarBackend.Capability {
    private static final String PERMISSION = "android.permission.CHANGE_CONFIGURATION", FIELD = "language";

    private final Context app;
    private final Supplier<? extends CarCalls> car;

    SystemLanguage(Context app, Supplier<? extends CarCalls> car) { this.app = app; this.car = car; }

    @Override public Setting setting() { return Setting.LANGUAGE; }

    @Override public boolean isSupported() {
        return app.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED && choices(FIELD).size() > 1 && now() != null;
    }

    @Override public List<String> choices(String field) { return CarLanguages.offered(Settings.System.getString(app.getContentResolver(), "LANGUAGE_SUPPORT_ARR")); }

    /** Asked of the system: this process hears of a change only later, on its main thread. */
    static String locale() {
        try {
            Object am = ActivityManager.class.getMethod("getService").invoke(null);
            Configuration c = (Configuration) Class.forName("android.app.IActivityManager").getMethod("getConfiguration").invoke(am);
            return c.getLocales().get(0).toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(Cars.TAG, "system language not read: " + e);
            return null;
        }
    }

    private String now() { return CarLanguages.ofLocale(locale()); }

    @Override public Map<String, Object> read() throws CarBackend.CarException {
        String now = now();
        if (now == null) throw new CarBackend.CarException("the language couldn't be read");
        return Collections.<String, Object>singletonMap(FIELD, now);
    }

    @Override public void write(Map<String, Object> v) throws CarBackend.CarException {
        Object want = v.get(FIELD);
        Integer n = Wire.codec(Setting.LANGUAGE, FIELD).encode(want);
        if (n == null || want.equals(now())) return;
        String code = (String) want;
        if (!choices(FIELD).contains(code)) throw new CarBackend.CarException("this car doesn't offer that language");
        CarCalls c = car.get();
        if (c == null) throw new CarBackend.CarException("the car isn't connected yet");
        // the car's own page does not look at the answer either: the screen's language is still worth changing
        String told = c.has("setting", "setInternationalLanguage") ? "returned " + c.raw("setting", "setInternationalLanguage", n) : "has no such call";
        keyboard(CarLanguages.asianKeyboard(code) ? "com.iflytek.inputmethod" : "com.android.inputmethod.latin");
        try {
            Class.forName("com.android.internal.app.LocalePicker").getMethod("updateLocale", Locale.class).invoke(null, Locale.forLanguageTag(CarLanguages.tag(code)));
        } catch (InvocationTargetException e) {
            Log.w(Cars.TAG, "language write refused: " + e.getCause());
            throw new CarBackend.CarException(e.getCause() instanceof SecurityException ? "this app isn't allowed to change the language (run the install script again to grant it)" : "the system refused the new language");
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(Cars.TAG, "language write failed: " + e);
            throw new CarBackend.CarException("this car's system has no way to change the language");
        }
        Log.w(Cars.TAG, "language write " + code + ": the car " + told + " for " + n + ", Android now says " + locale());
    }

    /** A keyboard that is not installed, or not allowed to be chosen, is no reason to leave the language. */
    private void keyboard(String pkg) {
        try {
            for (InputMethodInfo i : app.getSystemService(InputMethodManager.class).getEnabledInputMethodList())
                if (pkg.equals(i.getPackageName())) { Settings.Secure.putString(app.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD, i.getId()); return; }
        } catch (RuntimeException e) { Log.w(Cars.TAG, "keyboard not changed: " + e); }
    }

    @Override public void addListener(CarBackend.SettingListener l) { }

    @Override public void removeListener(CarBackend.SettingListener l) { }
}
