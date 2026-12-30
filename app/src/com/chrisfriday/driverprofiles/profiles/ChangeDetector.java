package com.chrisfriday.driverprofiles.profiles;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spec 7.2: while a profile is active, notice when any setting it manages no longer matches what the
 * profile saved (the driver changed it with the car's own controls), and offer to write the new values back
 * once the car is in Park. The driver picks which changes to keep. Nothing is ever forced back during a
 * drive: the profile is applied at the start, then the driver is in charge.
 */
public final class ChangeDetector {
    /** One setting that differs from the profile. */
    public static final class Change {
        public final Setting setting;
        public final Map<String, Object> saved, current;

        Change(Setting setting, Map<String, Object> saved, Map<String, Object> current) {
            this.setting = setting;
            this.saved = saved;
            this.current = current;
        }

        /** Ticked in the prompt to begin with. Safety systems are not: saving one needs a deliberate tick (spec 4.4). */
        public boolean suggested() { return !setting.isSafety(); }

        private boolean same(Change other) { return other != null && saved.equals(other.saved) && current.equals(other.current); }
    }

    /** A question for one driver. It waits ({@link #waiting}) until answered. */
    public static final class Prompt {
        public final String profileId;
        public final List<Change> changes;
        /** What is ticked to be saved; the driver's taps change it, so it is the same however often the question is drawn. */
        public final Set<Setting> ticked = java.util.Collections.synchronizedSet(EnumSet.noneOf(Setting.class));

        Prompt(String profileId, List<Change> c) {
            this.profileId = profileId;
            changes = c;
            for (Change change : c) if (change.suggested()) ticked.add(change.setting);
        }

        private Change of(Setting s) {
            for (Change c : changes) if (c.setting == s) return c;
            return null;
        }

        /** The same settings with the same values: nothing on screen would differ. */
        public boolean sameQuestion(Prompt other) {
            if (other == null || !profileId.equals(other.profileId) || changes.size() != other.changes.size()) return false;
            for (Change c : changes) if (!c.same(other.of(c.setting))) return false;
            return true;
        }
    }

    private Map<Setting, Map<String, Object>> shown = new EnumMap<>(Setting.class);   // what we last asked about
    /** The question asked and not yet answered. */
    private Prompt waiting;

    /**
     * While the Profile has the HUD's Automatic brightness on, the app itself moves the HUD's level through the drive, so a difference in the HUD's brightness is not the driver's
     * change and is neither offered nor compared. The value is returned unchanged for anything else.
     */
    static Map<String, Object> withoutAutoBrightness(Profile p, Setting s, Map<String, Object> value) {
        if (s != Setting.HUD || value == null || !value.containsKey("brightness")) return value;
        Profile.Entry hud = p.settings.get(Setting.HUD.key);
        if (!manages(hud) || !HudAutoBrightness.on(hud)) return value;
        Map<String, Object> m = new LinkedHashMap<>(value);
        m.remove("brightness");
        return m;
    }

    /** A Setting the Profile keeps fixed values for: ticked, and not set by the weather. Only these are compared with the car. */
    static boolean manages(Profile.Entry e) { return e != null && e.ticked && !e.weather; }

    /** What {@link #check} needs from the car: the current value of every Setting the Profile manages that the car supports and can read now. */
    public static Map<Setting, Map<String, Object>> readings(Profile p, CarBackend car) {
        Map<Setting, Map<String, Object>> now = new EnumMap<>(Setting.class);
        for (Setting s : Setting.values()) {
            if (!manages(p.settings.get(s.key))) continue;
            try {
                CarBackend.Capability cap = car.capability(s);
                if (cap.isSupported()) now.put(s, asSaved(p.settings.get(s.key).config, cap, cap.read()));
            } catch (CarBackend.CarException ignored) { }
        }
        Map<String, Object> climate = now.get(Setting.CLIMATE);
        Object savedRecirc = p.settings.get(Setting.CLIMATE.key) == null ? null : p.settings.get(Setting.CLIMATE.key).config.get("recirculation");
        if (climate != null && savedRecirc != null && Boolean.TRUE.equals(climate.get("recirculation")) && parkingRecirculationOn(car)) {   // see below: the car turned it on itself when it was parked. It never turns it off, so off is the driver's
            climate = new LinkedHashMap<>(climate);
            climate.put("recirculation", savedRecirc);
            now.put(Setting.CLIMATE, climate);
        }
        return now;
    }

    /**
     * True when the car's "Auto Internal Circulation upon Parking" is on. The car then turns the recirculation on by itself when it is put into Park, so
     * the recirculation it shows then is not the driver's change and is not offered for saving. Unreadable or not fitted: false, and it is compared as usual.
     */
    static boolean parkingRecirculationOn(CarBackend car) {
        try {
            CarBackend.Capability extras = car.capability(Setting.AC_EXTRAS);
            return extras.isSupported() && Boolean.TRUE.equals(extras.read().get("parkingRecirculation"));
        } catch (CarBackend.CarException e) {
            return false;
        }
    }

    /**
     * A field the car decides for itself, both as saved and as it stands now (the fan on Auto, the alarm speed while the alarm is off), reads as
     * saved: it is neither a change to ask about nor one to save.
     */
    private static Map<String, Object> asSaved(Map<String, Object> saved, CarBackend.Capability cap, Map<String, Object> now) {
        java.util.Set<String> own = new java.util.HashSet<>(cap.notCompared(saved));
        own.retainAll(cap.notCompared(now));
        if (own.isEmpty()) return now;
        Map<String, Object> out = new LinkedHashMap<>(now);
        for (String k : own) if (saved.containsKey(k)) out.put(k, saved.get(k));
        return out;
    }

    /** How far something may still coast after its move was stopped and its position noted, on top of the Setting's own tolerance. */
    static final int COAST = 2;

    /**
     * A seat or mirror the Load left short (the car was put into Drive before it arrived, or its move never began) stands where the driver did not put
     * it. Each part of it that is still there reads as saved in {@code now}: neither a change to ask about nor one to save. A part the driver has moved
     * since is compared as usual.
     * @param left {@link ProfileLoader#leftShort}
     */
    public static void leaveUnfinished(Profile p, Map<Setting, Map<String, Object>> now, Map<Setting, Map<String, Object>> left) {
        for (Map.Entry<Setting, Map<String, Object>> l : left.entrySet()) {
            Setting s = l.getKey();
            Map<String, Object> seen = now.get(s);
            Profile.Entry e = p.settings.get(s.key);
            if (seen == null || e == null) continue;
            Map<String, Object> out = new LinkedHashMap<>(seen);
            for (Map.Entry<String, Object> f : l.getValue().entrySet()) {
                Object saved = e.config.get(f.getKey());
                boolean number = f.getValue() instanceof Number;
                if (number ? apart(f.getValue(), saved) > s.tolerance() && apart(seen.get(f.getKey()), f.getValue()) <= s.tolerance() + COAST
                        : saved != null && !saved.equals(f.getValue()) && f.getValue() != null && f.getValue().equals(seen.get(f.getKey()))) out.put(f.getKey(), saved);
            }
            now.put(s, out);
        }
    }

    /** How far apart two positions are; NaN, which compares false with everything, when either is not a number. */
    private static double apart(Object a, Object b) {
        return a instanceof Number && b instanceof Number ? Math.abs(((Number) a).doubleValue() - ((Number) b).doubleValue()) : Double.NaN;
    }

    /** How long after Reverse the mirrors are given to come back from their automatic tilt. The owner says they move quickly; not timed (see the mirror log). */
    static final long MIRROR_SETTLE_MS = 5_000;
    private boolean reversing;
    private long leftReverse = -MIRROR_SETTLE_MS;

    /** Every gear the car reports, with a clock in milliseconds that only goes forward. */
    public synchronized void gear(CarState.Gear g, long at) {
        if (reversing && g != CarState.Gear.R) leftReverse = at;
        reversing = g == CarState.Gear.R;
    }

    /**
     * The car tilts its mirrors down in Reverse, which is not the driver's change. While they may still be tilted this takes the mirrors out of
     * {@code now} (a question already waiting keeps them) and returns how long until they can be compared; otherwise 0.
     */
    public synchronized long holdTiltedMirrors(Map<Setting, Map<String, Object>> now, long at) {
        long left = reversing ? MIRROR_SETTLE_MS : leftReverse + MIRROR_SETTLE_MS - at;
        if (left <= 0 || now.remove(Setting.MIRROR_POSITION) == null) return 0;
        return left;
    }

    /** The active profile changed (or none): forget what we had asked about, and nothing waits. */
    public synchronized void reset() {
        shown = new EnumMap<>(Setting.class);
        waiting = null;
    }

    /** The question to put in front of the driver; null when there is none. */
    public synchronized Prompt waiting() { return waiting; }

    /** The driver has dealt with {@code p}, whatever they chose. A newer question than that one goes on waiting. */
    public synchronized void answered(Prompt p) {
        if (waiting == p) waiting = null;
    }

    /**
     * Call when the car is put into Park.
     * @param now current readings, keyed by setting (only the ones the car supports and could read)
     * @param movementPending the loader still has seat/mirror moves queued, so the car hasn't caught
     *        up with the profile yet and a difference means nothing
     * @return a prompt to show, or null. Settings set by the weather are skipped. While this driver has a question unanswered,
     *         the new one holds all of it that still differs as well as what has happened since, with the driver's ticks where nothing changed; if
     *         nothing differs any more, null and nothing waits.
     */
    public synchronized Prompt check(Profile p, CarState st, boolean movementPending,
                                     Map<Setting, Map<String, Object>> now) {
        if (p == null || !p.offerSaveChanges || movementPending) return null;
        if (st.mode != null || !st.isParked()) return null;   // camping and rest modes change a lot by themselves
        final Prompt open = waiting != null && waiting.profileId.equals(p.id) ? waiting : null;
        if (open != null) for (Change c : open.changes) shown.remove(c.setting);   // never answered: still to be asked
        List<Change> changed = new ArrayList<>();
        for (Map.Entry<Setting, Map<String, Object>> r : now.entrySet()) {
            Setting s = r.getKey();
            Profile.Entry e = p.settings.get(s.key);
            if (!manages(e) || e.config.isEmpty() || r.getValue() == null) continue;
            Map<String, Object> saved = withoutAutoBrightness(p, s, e.config), seen = withoutAutoBrightness(p, s, r.getValue());
            if (ProfileLoader.diff(saved, seen, s.tolerance()) == null) { shown.remove(s); continue; }   // matches again
            Map<String, Object> asked = shown.get(s);
            if (asked != null && ProfileLoader.diff(asked, seen, s.tolerance()) == null) continue;   // already asked about this
            changed.add(new Change(s, new LinkedHashMap<>(e.config), new LinkedHashMap<>(seen)));
        }
        if (open != null) {   // one the car cannot answer for just now stays in the question
            for (Change c : open.changes) if (!now.containsKey(c.setting) && manages(p.settings.get(c.setting.key))) changed.add(c);
        }
        if (changed.isEmpty()) {
            if (open != null) waiting = null;
            return null;
        }
        for (Change c : changed) shown.put(c.setting, c.current);
        Prompt next = new Prompt(p.id, changed);
        if (open != null) {
            for (Change c : changed) {
                if (!c.same(open.of(c.setting))) continue;
                if (open.ticked.contains(c.setting)) next.ticked.add(c.setting); else next.ticked.remove(c.setting);
            }
        }
        return waiting = next;
    }

    /** Write the chosen changes into the profile. The rest are left as asked about (not offered again until they change). */
    public synchronized void accept(Profile p, Prompt pr, Set<Setting> chosen, ProfileStore store) throws IOException {
        answered(pr);
        for (Change c : pr.changes) if (chosen.contains(c.setting)) shown.remove(c.setting);
        store.change(p.id, saved -> {
            for (Change c : pr.changes) {
                if (!chosen.contains(c.setting)) continue;
                Profile.Entry e = saved.entry(c.setting.key);
                Map<String, Object> next = new LinkedHashMap<>(e.config);   // a part the car could not give, or that Auto owns (the HUD's brightness), stays as saved
                next.putAll(c.current);
                e.config = next;
            }
        });
    }

    /** Don't ask again: turn the offer off for this profile (spec 5.5). */
    public synchronized void disable(Profile p, ProfileStore store) throws IOException {
        store.change(p.id, saved -> saved.offerSaveChanges = false);
        reset();
    }
}
