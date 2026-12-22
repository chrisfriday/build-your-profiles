package com.chrisfriday.driverprofiles.profiles;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The car's own Automatic Driver Seat (the Easy entry setting) moves the seat by itself when the door opens, and that interferes with putting a saved
 * seat position back. So when a profile is about to manage the driver's seat position, the owner is advised to turn it off, and offered a way to.
 * {@link #advise} says whether to ask, {@link #turnOff} does it. The screens only carry the question. Pure Java, tested with the fake car.
 */
public final class AutoSeatAdvice {
    private AutoSeatAdvice() {}

    /** True when this car has Automatic Driver Seat, it is on right now, and the car can move its seat to a saved position. A car that cannot be read is not nagged. */
    public static boolean advise(CarBackend car) {
        try {
            if (!car.capability(Setting.SEAT_POSITION).isSupported()) return false;
            CarBackend.Capability easy = car.capability(Setting.EASY_ENTRY);
            if (!easy.isSupported()) return false;
            return Boolean.TRUE.equals(easy.read().get("on"));
        } catch (CarBackend.CarException e) {
            return false;
        }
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
