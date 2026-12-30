package com.chrisfriday.driverprofiles.profiles;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The car's own Automatic Driver Seat (the Easy entry setting) moves the seat by itself when the door opens, and that interferes with putting a saved
 * seat position back. So when a profile is about to manage the driver's seat position, the owner is advised to turn it off, and offered a way to.
 * {@link #advise} says whether to ask, {@link #turnOff} does it on the car and {@link #keepOff} in the Profile. The screens only carry the question. Pure Java, tested with the fake car.
 */
public final class AutoSeatAdvice {
    private AutoSeatAdvice() {}

    /**
     * True when this car has Automatic Driver Seat, the car can move its seat to a saved position, and it is on right now or {@code p} would switch it on at its next
     * Load. A car that cannot be read is not nagged.
     */
    public static boolean advise(CarBackend car, Profile p) {
        return applies(car) && (wantsOn(p) || isOn(car));
    }

    /** True when the car says it is on right now. A car without it, or that cannot be read, says no. */
    public static boolean isOn(CarBackend car) {
        try {
            CarBackend.Capability easy = car.capability(Setting.EASY_ENTRY);
            return easy.isSupported() && Boolean.TRUE.equals(easy.read().get("on"));
        } catch (CarBackend.CarException e) {
            return false;
        }
    }

    private static boolean wantsOn(Profile p) {
        Profile.Entry e = p == null ? null : p.settings.get(Setting.EASY_ENTRY.key);
        return e != null && e.ticked && Boolean.TRUE.equals(e.config.get("on"));
    }

    /** The other half of {@link #turnOff}: a Profile that has it ticked on now holds off, so its next Load does not switch it on again. One that leaves it alone is not touched. */
    public static void keepOff(Profile p) {
        if (wantsOn(p)) p.entry(Setting.EASY_ENTRY.key).config.put("on", Boolean.FALSE);
    }

    /** Turn Automatic Driver Seat off, leaving its distances as they are. True when the car took it. */
    public static boolean turnOff(CarBackend car) {
        try {
            CarBackend.Capability easy = car.capability(Setting.EASY_ENTRY);
            Map<String, Object> now = new LinkedHashMap<>(easy.read());
            now.put("on", Boolean.FALSE);
            easy.write(now);
            return true;
        } catch (CarBackend.CarException e) {
            return false;
        }
    }

    public static boolean applies(CarBackend car) {
        return car.capability(Setting.SEAT_POSITION).isSupported() && car.capability(Setting.EASY_ENTRY).isSupported();
    }
}
