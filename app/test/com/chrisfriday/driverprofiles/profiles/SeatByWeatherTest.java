package com.chrisfriday.driverprofiles.profiles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Seat by weather: when the outside temperature turns the driver's seat on, every case that leaves it alone, the profile's file, and the run against the pretend car. */
public class SeatByWeatherTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

    static SeatByWeather.Outside out(Integer c) { return new SeatByWeather.Outside(c, "raw"); }
    static SeatByWeather.Decision d(int below, int above, Integer c, String heat, String vent) {
        return SeatByWeather.decide(below, "high", above, "low", out(c), heat, vent);
    }

    static ProfileLoader.Result load(FakeCarBackend car, Profile p) { return new ProfileLoader(car).load(p, 0); }

    public static void main(String[] a) throws Exception {
        SeatByWeather.Decision cold = d(16, 30, 10, "off", "off");
        check("driverHeat".equals(cold.field) && "high".equals(cold.level), "seat by weather: colder than the limit turns the heating on at the chosen level");
        SeatByWeather.Decision hot = d(16, 30, 35, "off", "off");
        check("driverVent".equals(hot.field) && "low".equals(hot.level), "seat by weather: hotter than the limit turns the ventilation on at its own level");
        check(d(16, 30, 22, "off", "off").field == null, "seat by weather: in between leaves it alone");
        check(d(16, 30, 16, "off", "off").field == null && d(16, 30, 30, "off", "off").field == null, "seat by weather: exactly on a limit is not past it");
        check(d(0, 30, 0, "off", "off").field == null && d(16, 0, 40, "off", "off").field == null, "seat by weather: a limit that is Off does nothing");
        check(d(0, 0, 5, "off", "off").why.equals("off"), "seat by weather: no rule at all is quiet");
        check(d(16, 30, null, "off", "off").field == null, "seat by weather: no usable outside temperature starts nothing");
        check(d(16, 30, 5, "low", "off").field == null && d(16, 30, 5, "off", "high").field == null, "seat by weather: a seat already heated or ventilated is left as it is");
        check(d(16, 30, 5, null, null).field == null, "seat by weather: a seat that could not be read is left alone");
        check(SeatByWeather.plausible(255) == null && SeatByWeather.plausible(Integer.MIN_VALUE) == null && SeatByWeather.plausible(32) == 32 && SeatByWeather.plausible(-10) == -10, "seat by weather: 255 and no answer are not temperatures");
        check(!cold.why.contains("Alex"), "seat by weather: the log line holds raw numbers and no driver");

        // the file
        Profile p = new Profile();
        p.id = "p"; p.name = "P";
        check(!p.toMap().containsKey("seatHeatBelow"), "seat by weather: a profile with no rule reads the same as before");
        p.seatHeatBelow = 12; p.seatHeatLevel = "high"; p.seatVentAbove = 30; p.seatVentLevel = "low";
        Profile back = Profile.fromMap(p.toMap());
        check(back.seatHeatBelow == 12 && "high".equals(back.seatHeatLevel) && back.seatVentAbove == 30 && "low".equals(back.seatVentLevel), "seat by weather: the rule survives saving and reading");
        check(p.copyOf("x", "X").seatHeatBelow == 12, "seat by weather: a copied profile keeps the rule");
        Map<String, Object> junk = p.toMap();
        junk.put("seatHeatLevel", "banana");
        check("low".equals(Profile.fromMap(junk).seatHeatLevel), "seat by weather: a level that is neither is Low");

        // against the pretend car
        FakeCarBackend car = new FakeCarBackend();
        Profile q = new Profile();
        q.id = "q"; q.name = "Q";
        q.seatHeatBelow = 16; q.seatHeatLevel = "high";
        Profile.Entry seat = new Profile.Entry();
        seat.ticked = true;
        seat.weather = true;
        q.settings.put(Setting.SEAT_CLIMATE.key, seat);
        car.command("outside", new HashMap<String, String>() {{ put("value", "9"); }});
        load(car, q);
        check(car.writeLog().toString().contains("driverHeat") && car.writeLog().toString().contains("high"), "seat by weather: the pretend car's seat heating went on: " + car.writeLog());
        int writes = car.writeLog().size();
        load(car, q);
        check(car.writeLog().size() == writes, "seat by weather: a second run finds the seat on and writes nothing");
        Profile fixed = new Profile();
        fixed.id = "f"; fixed.name = "F"; fixed.seatHeatBelow = 16;
        Profile.Entry fx = new Profile.Entry(); fx.ticked = true;
        fixed.settings.put(Setting.SEAT_CLIMATE.key, fx);
        FakeCarBackend cold3 = new FakeCarBackend();
        cold3.command("outside", new HashMap<String, String>() {{ put("value", "5"); }});
        load(cold3, fixed);
        check(!cold3.writeLog().toString().contains("driverHeat\"=high") && !cold3.writeLog().toString().contains("driverHeat=high"), "seat by weather: Seat climate on Fixed settings is not touched by the weather: " + cold3.writeLog());
        q.id = "q";
        Profile.Entry saved = Profile.fromMap(q.toMap()).settings.get(Setting.SEAT_CLIMATE.key);
        check(saved.ticked && saved.weather, "seat by weather: the Automatic by weather choice survives saving and reading");
        Profile plain = new Profile(); plain.id = "p2"; plain.name = "P2";
        Profile.Entry pe = new Profile.Entry(); pe.ticked = true; plain.settings.put(Setting.SEAT_CLIMATE.key, pe);
        check(!plain.toMap().toString().contains("weather"), "seat by weather: a profile that never chose it reads the same as before");
        // fixed values left in the entry from before are not written for a seat set by the weather
        FakeCarBackend loaded = new FakeCarBackend();
        Profile wp = new Profile(); wp.id = "w"; wp.name = "W";
        Profile.Entry we = new Profile.Entry(true, null); we.weather = true;
        we.config.put("driverHeat", "high");
        wp.settings.put(Setting.SEAT_CLIMATE.key, we);
        load(loaded, wp);
        check(loaded.writeLog().isEmpty(), "seat by weather: a profile with no rule writes no fixed values for a seat set by the weather: " + loaded.writeLog());
        Profile.Entry notWeather = new Profile.Entry(true, null);
        notWeather.config.put("driverHeat", "high");
        Profile fp = new Profile(); fp.id = "g"; fp.name = "G"; fp.settings.put(Setting.SEAT_CLIMATE.key, notWeather);
        FakeCarBackend loaded2 = new FakeCarBackend();
        load(loaded2, fp);
        check(!loaded2.writeLog().isEmpty(), "seat by weather: ...while the same profile on Fixed settings does write it");

        // a car with only one of the two: the rule works with whichever can be read
        check("driverVent".equals(d(16, 30, 35, null, "off").field), "seat by weather: ventilation alone is enough to ventilate");
        check("driverHeat".equals(d(16, 30, 5, "off", null).field), "seat by weather: heating alone is enough to heat");
        check(d(16, 30, 35, "off", null).field == null && d(16, 30, 35, "low", null).field == null, "seat by weather: the one it would turn on must be readable, and the other one on still counts");
        Profile unticked = new Profile();
        unticked.id = "u"; unticked.name = "U"; unticked.seatHeatBelow = 16;
        FakeCarBackend cold2 = new FakeCarBackend();
        cold2.command("outside", new HashMap<String, String>() {{ put("value", "5"); }});
        load(cold2, unticked);
        check(cold2.writeLog().isEmpty(), "seat by weather: with Seat climate not ticked the seat is left alone");
        FakeCarBackend mild = new FakeCarBackend();
        mild.command("outside", new HashMap<String, String>() {{ put("value", "22"); }});
        load(mild, q);
        check(mild.writeLog().isEmpty(), "seat by weather: a mild day writes nothing");
        FakeCarBackend blind = new FakeCarBackend();
        load(blind, q);
        check(blind.writeLog().isEmpty(), "seat by weather: no outside reading writes nothing");
        // what is not read is left out, never called off
        check(SeatFans.reading(-1, -1, -1, -1).isEmpty(), "seat reading: nothing read yet is nothing, not four times off");
        Map<String, Object> part = SeatFans.reading(SeatFans.OFF, -1, -1, SeatFans.HIGH);
        check(part.size() == 2 && "off".equals(part.get("driverHeat")) && "high".equals(part.get("passengerVent")), "seat reading: what was read is there: " + part);

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
