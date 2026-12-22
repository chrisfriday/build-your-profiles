package com.chrisfriday.driverprofiles.profiles;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A driver's own rule for their seat, from the temperature outside: colder than a limit turns the seat heating on (Low or High), hotter than another
 * turns the seat ventilation on. It runs when that driver's Profile loads, the first moment the car knows whose seat it is. The cabin's own temperature is
 * not something the car gives an app (its A/C screen shows only the outside reading and the set-points), so the outside reading stands in for it.
 *
 * The rule is the third way to apply the profile's Seat climate, beside Settings last used and Fixed settings: Automatic by weather. In that mode the load
 * writes no fixed values for the seats and this does the work. It only ever turns a seat on: a seat already heated or ventilated, by a remote start or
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

    /** @param heat and @param vent are the driver's seat now, as the car reads it: "off", "low" or "high", or null when it could not be read */
    public static Decision decide(int heatBelow, String heatLevel, int ventAbove, String ventLevel, Outside out, String heat, String vent) {
        if (heatBelow == 0 && ventAbove == 0) return new Decision(null, null, "off");
        if (out.c == null) return new Decision(null, null, "no usable outside temperature (" + out.detail + ")");
        if (heat == null || vent == null) return new Decision(null, null, "could not read the seat");
        if (!"off".equals(heat) || !"off".equals(vent)) return new Decision(null, null, "the seat is already on");
        int t = out.c;
        if (heatBelow != 0 && t < heatBelow) return new Decision("driverHeat", level(heatLevel), "outside " + t + " is below " + heatBelow + ", seat heating " + level(heatLevel) + " (" + out.detail + ")");
        if (ventAbove != 0 && t > ventAbove) return new Decision("driverVent", level(ventLevel), "outside " + t + " is above " + ventAbove + ", seat ventilation " + level(ventLevel) + " (" + out.detail + ")");
        return new Decision(null, null, "outside " + t + " is within the limits (" + out.detail + ")");
    }

    private static String level(String s) { return HIGH.equals(s) ? HIGH : LOW; }

    /** Reads the car, decides, and turns the seat on when the rule says so. Logs one line, or none when the Profile has no rule. Run off the main thread: these are calls to the car. */
    public static void apply(CarBackend car, Profile p, Consumer<String> log) {
        if (p.seatHeatBelow == 0 && p.seatVentAbove == 0) return;
        Profile.Entry sc = p.settings.get(Setting.SEAT_CLIMATE.key);
        if (sc == null || !sc.ticked || !sc.weather) return;   // only when Seat climate is ticked and set to Automatic by weather
        CarBackend.Capability cap = car.capability(Setting.SEAT_CLIMATE);
        if (!cap.isSupported()) { log.accept("seat by weather: left alone, this car has no seat climate"); return; }
        String heat = null, vent = null;
        try {
            Map<String, Object> now = cap.read();
            heat = now.get("driverHeat") == null ? null : String.valueOf(now.get("driverHeat"));
            vent = now.get("driverVent") == null ? null : String.valueOf(now.get("driverVent"));
        } catch (CarBackend.CarException e) { log.accept("seat by weather: left alone, could not read the seat: " + e.getMessage()); return; }
        Decision d = decide(p.seatHeatBelow, p.seatHeatLevel, p.seatVentAbove, p.seatVentLevel, car.outsideTemperature(), heat, vent);
        if (d.field == null) { log.accept("seat by weather: left alone, " + d.why); return; }
        Map<String, Object> w = new HashMap<>();
        w.put(d.field, d.level);
        try {
            cap.write(w);
            log.accept("seat by weather: " + d.why);
        } catch (CarBackend.CarException e) { log.accept("seat by weather: the car refused, " + e.getMessage()); }
    }
}
