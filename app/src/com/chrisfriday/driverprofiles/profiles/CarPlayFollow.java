package com.chrisfriday.driverprofiles.profiles;

import java.util.List;

/**
 * CarPlay following the loaded profile's phone (SPEC 9.12), once Check settings has shown the move works on this car. A connected phone is asked for at
 * once, and once more if CarPlay was still starting. A phone that is not connected gets 10 seconds to come by itself, then is asked for anyway, once: with
 * another phone on CarPlay it never comes by itself, and the car's own Connected Devices page asks the same way (seen on the car 2026-12-26). If
 * CarPlay does not arrive, the phone that had it gets it back. Pure Java: the car is behind {@link Env}.
 */
public final class CarPlayFollow {
    /** The car, as far as this needs it. Calls block; {@code sleep} returns false when the thread is told to stop. */
    public interface Env {
        /** The phones the car lists; null when it did not answer. */
        List<CarPlaySwitch.Phone> phones();
        /** Whether the car said which phone is on wireless CarPlay, and its address (null for none). */
        boolean activeKnown();
        String activeMac();
        /** Ask the car to move CarPlay to this phone. False when the request could not be made. */
        boolean send(CarPlaySwitch.Phone phone);
        boolean sleep(long ms);
        /** A line for the CarPlay log. */
        default void log(String line) {}
    }

    public enum Outcome { ALREADY_THERE, MOVED, LEFT_ALONE, DID_NOT_ARRIVE, STOPPED }

    /** Why CarPlay is not on the phone, as last seen; NONE when it is, or the follow was stopped. {@code text} is for the log. */
    public enum Why {
        NONE(""),
        NO_SERVICE("the car's CarPlay service could not be opened"),
        NO_PHONES("the car did not list its phones"),
        ACTIVE_UNKNOWN("the car did not say which phone is on CarPlay"),
        NOT_LISTED("the car does not list that phone"),
        NOT_READY("the phone was not connected for wireless CarPlay"),
        REFUSED("the car did not take the request"),
        NOT_ARRIVED("the car took the request, but CarPlay did not switch");

        public final String text;
        Why(String text) { this.text = text; }
    }

    public static final class Result {
        public final Outcome outcome;
        public final Why why;
        public final String text;
        Result(Outcome o, Why why, String text) { this.outcome = o; this.why = why; this.text = text; }
    }

    /** One look every 2 seconds, up to 4 minutes: a phone that comes into the car after it was switched on can take a couple of minutes to connect. A second request only if CarPlay has not arrived 30 seconds after the first. */
    static final long STEP_MS = 2000;
    static final int STEPS = 120, RETRY_AFTER = 15;
    /** A phone that is not connected is asked for anyway after 10 seconds, once. The car then has 60 seconds to find it before the phone that had CarPlay gets it back. */
    static final int ASK_ANYWAY_AFTER = 5, GIVE_BACK_AFTER = 30;

    private CarPlayFollow() {}

    public static Result run(Env env, String mac) {
        int sends = 0, sentAt = 0;
        boolean refused = false, gaveBack = false, away = false;
        CarPlaySwitch.Phone had = null;   // the phone CarPlay was taken from
        Why why = Why.NO_PHONES;
        String said = null;
        for (int i = 0; i < STEPS; i++) {
            List<CarPlaySwitch.Phone> phones = env.phones();
            if (phones == null) why = Why.NO_PHONES;
            else {
                boolean known = env.activeKnown();
                String active = env.activeMac();
                CarPlaySwitch.Step step = CarPlaySwitch.decide(phones, mac, known, active);
                CarPlaySwitch.Phone wanted = CarPlaySwitch.find(phones, mac);
                away = wanted != null && !wanted.connected;
                String seen = "load: wanted " + (wanted == null ? "a phone the car does not list" : CarPlayMove.number(phones, wanted)) + ", step " + step
                        + ", the car lists " + CarPlayMove.describe(phones, active);
                if (!seen.equals(said)) { env.log(seen); said = seen; }   // only what has changed
                if (step == CarPlaySwitch.Step.ALREADY_ON)
                    return sends == 0 ? new Result(Outcome.ALREADY_THERE, Why.NONE, "CarPlay is on this phone already") : new Result(Outcome.MOVED, Why.NONE, "CarPlay moved to this phone");
                boolean ask = false;
                if (step == CarPlaySwitch.Step.UNKNOWN) why = Why.ACTIVE_UNKNOWN;
                else if (step == CarPlaySwitch.Step.NOT_HERE) {
                    why = wanted == null ? Why.NOT_LISTED : Why.NOT_READY;
                    ask = away && wanted.wireless && sends == 0 && !refused && i >= ASK_ANYWAY_AFTER;
                    if (ask) env.log("load: the phone is not connected, asking for it anyway");
                    else if (sends > 0 && !gaveBack && i - sentAt >= GIVE_BACK_AFTER) { giveBack(env, had); gaveBack = true; }
                }
                else ask = sends == 0 || sends == 1 && i - sentAt >= RETRY_AFTER;
                if (ask) {
                    CarPlaySwitch.Phone on = active == null ? null : CarPlaySwitch.find(phones, active);
                    if (on != null) had = on;
                    if (env.send(wanted)) { sends++; sentAt = i; }
                    else { refused = true; if (away) giveBack(env, had); }   // a connected phone is asked again at the next look, so CarPlay is given back only at the end
                }
            }
            if (!env.sleep(STEP_MS)) return new Result(Outcome.STOPPED, Why.NONE, "stopped");
        }
        giveBack(env, had);
        if (sends > 0) return new Result(Outcome.DID_NOT_ARRIVE, away ? Why.NOT_READY : Why.NOT_ARRIVED, "asked " + sends + " time" + (sends == 1 ? "" : "s") + ", but CarPlay did not arrive");
        if (refused) why = Why.REFUSED;
        return new Result(Outcome.LEFT_ALONE, why, "CarPlay was left alone: " + why.text);
    }

    /** Ask for CarPlay on the phone it was taken from, only when no phone is on it now. */
    private static void giveBack(Env env, CarPlaySwitch.Phone had) {
        if (had == null || !env.activeKnown() || env.activeMac() != null) return;
        env.log("load: CarPlay did not come, giving it back to the phone that had it");
        env.send(had);
    }
}
