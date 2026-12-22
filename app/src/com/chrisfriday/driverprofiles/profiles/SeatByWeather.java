package com.chrisfriday.driverprofiles.profiles;

import java.util.Map;

/**
 * A driver's own rule for their seat, from the temperature outside: colder than a limit turns the seat heating on (Low or High), hotter than another
 * turns the seat ventilation on. It is part of that driver's Load (ProfileLoader), the first moment the car knows whose seat it is. The cabin's own temperature is
 * not something the car gives an app (its A/C screen shows only the outside reading and the set-points), so the outside reading stands in for it.
 *
 * The rule is the third way to apply the profile's Seat climate, beside Settings last used and Fixed settings: Automatic by weather. In that mode the Load
 * writes no fixed values for the seats, only what this decides. It only ever turns a seat on: a seat already heated or ventilated, by a remote start or
 * the driver's own hand, is left as it is.
 */
public final class SeatByWeather {
    private SeatByWeather() {}

    /** Limits the editor offers; 0 is Off. Whole degrees Celsius outside. */
    public static final int[] HEAT_BELOW = {0, 8, 12, 16, 20};
    public static final int[] VENT_ABOVE = {0, 24, 27, 30, 33};
    public static final String LOW = "low", HIGH = "high";

    /** What the car said about the outside: null degrees when there was no usable reading in Celsius. {@code detail} is the raw numbers, for the log. */
    public static final class Outside {
        public final Integer c;
        public final String detail;
        public Outside(Integer c, String detail) { this.c = c; this.detail = detail; }
        public static Outside unknown(String detail) { return new Outside(null, detail); }
    }

    /** A reading the car could really have given: whole degrees Celsius, not the 255 it uses for "not available". */
    public static Integer plausible(int raw) { return raw >= -40 && raw <= 60 ? raw : null; }

    public static final class Decision {
        /** "driverHeat" or "driverVent", or null for nothing to do. */
        public final String field;
        public final String level;
        /** One line for startup-log.txt, with nothing about the driver. */
        public final String why;
        Decision(String field, String level, String why) { this.field = field; this.level = level; this.why = why; }
    }

    /** Does this Profile have a rule at all: a limit that is not Off. */
    public static boolean hasRule(Profile p) { return p.seatHeatBelow != 0 || p.seatVentAbove != 0; }

    /**
     * What this Profile's rule asks of the seat now, from the car's own readings. Writes nothing: the Load does the writing, so its snapshot, Undo,
     * second try and report cover the seat like any other Setting.
     */
    public static Decision resolve(CarBackend car, Profile p) {
        String heat, vent;
        try {
            Map<String, Object> now = car.capability(Setting.SEAT_CLIMATE).read();
            heat = now.get("driverHeat") == null ? null : String.valueOf(now.get("driverHeat"));
            vent = now.get("driverVent") == null ? null : String.valueOf(now.get("driverVent"));
        } catch (CarBackend.CarException e) { return new Decision(null, null, "left alone, could not read the seat: " + e.getMessage()); }
        return decide(p.seatHeatBelow, p.seatHeatLevel, p.seatVentAbove, p.seatVentLevel, car.outsideTemperature(), heat, vent);
    }

    /**
     * @param heat and @param vent are the driver's seat now, as the car reads it: "off", "low" or "high", or null when it could not be read or the car
     *             does not have it. Only the one the rule wants to turn on has to be readable.
     */
    public static Decision decide(int heatBelow, String heatLevel, int ventAbove, String ventLevel, Outside out, String heat, String vent) {
        if (heatBelow == 0 && ventAbove == 0) return new Decision(null, null, "off");
        if (out.c == null) return new Decision(null, null, "left alone, no usable outside temperature (" + out.detail + ")");
        if (on(heat) || on(vent)) return new Decision(null, null, "left alone, the seat is already on");
        int t = out.c;
        if (heatBelow != 0 && t < heatBelow) {
            if (heat == null) return new Decision(null, null, "left alone, could not read the seat heating");
            return new Decision("driverHeat", level(heatLevel), "outside " + t + " is below " + heatBelow + ", seat heating " + level(heatLevel) + " (" + out.detail + ")");
        }
        if (ventAbove != 0 && t > ventAbove) {
            if (vent == null) return new Decision(null, null, "left alone, could not read the seat ventilation");
            return new Decision("driverVent", level(ventLevel), "outside " + t + " is above " + ventAbove + ", seat ventilation " + level(ventLevel) + " (" + out.detail + ")");
        }
        return new Decision(null, null, "left alone, outside " + t + " is within the limits (" + out.detail + ")");
    }

    private static boolean on(String level) { return level != null && !"off".equals(level); }

    private static String level(String s) { return HIGH.equals(s) ? HIGH : LOW; }
}
