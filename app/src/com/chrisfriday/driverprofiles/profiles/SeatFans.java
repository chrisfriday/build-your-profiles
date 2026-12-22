package com.chrisfriday.driverprofiles.profiles;

public final class SeatFans {
    private SeatFans() {}

    public static final int OFF = 0, LOW = 1, HIGH = 2;

    /** The setting service's getter for a seat's ventilation. */
    public static String ventGetter(boolean driver) { return driver ? "getSeatVentilatingState" : "getSeatVentilatingNotL1PState"; }

    /** The setting service's setter for a seat's ventilation. */
    public static String ventSetter(boolean driver) { return driver ? "setSeatVentilatingStateDriver" : "setSeatVentilatingStatePassenger"; }

    /**
     * The Seat climate value for four levels, each {@link #OFF}, {@link #LOW}, {@link #HIGH}, or below zero for one that has not been read or is not fitted. Such a
     * one is left out, never called "off": Seat by weather would take the seat for free, and an Undo would switch off what was running.
     */
    public static java.util.Map<String, Object> reading(int driverHeat, int driverVent, int passengerHeat, int passengerVent) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        if (driverHeat >= 0) m.put("driverHeat", name(driverHeat));
        if (driverVent >= 0) m.put("driverVent", name(driverVent));
        if (passengerHeat >= 0) m.put("passengerHeat", name(passengerHeat));
        if (passengerVent >= 0) m.put("passengerVent", name(passengerVent));
        return m;
    }

    /** The level a config value names; anything unknown, null included, is off. */
    public static int level(Object configValue) {
        return "high".equals(configValue) ? HIGH : "low".equals(configValue) ? LOW : OFF;
    }

    /** The config value for a level; anything unknown is "off". */
    public static String name(int level) {
        return level == HIGH ? "high" : level == LOW ? "low" : "off";
    }

    /** The level a car reading means ({@link #OFF}, {@link #LOW}, {@link #HIGH}), or -1 for a number that is not 1..3. */
    public static int fromRead(int raw) { return raw >= 1 && raw <= 3 ? raw - 1 : -1; }

    /** The number to send for a level: 1 high, 2 low, 3 off (anything else is off). */
    public static int toWrite(int level) { return level == HIGH ? 1 : level == LOW ? 2 : 3; }
}
