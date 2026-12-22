package com.chrisfriday.driverprofiles.profiles;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * One JSON file per profile plus index.json (order, last used, recently used), all under one directory
 * (spec 4.3). Every write goes to a temp file, onto the disk, and is then renamed, so a power cut can't leave half a file.
 *
 * A file that can't be understood all the same is set aside, never deleted: it is renamed to end in ".damaged", its driver is left out, and the others
 * go on as before. Without a usable index the drivers are found again from their own files. A file from a newer app is not damaged: it stays, and
 * reading it is an IOException.
 *
 * Outside this package a Profile is written with {@link #change}, never by saving a copy read earlier: a screen, a prompt or an upload holds its copy
 * for a while, and saving all of it would undo whatever else was saved in between.
 */
public final class ProfileStore {
    public static final int MAX_PROFILES = 8;
    public static final int INDEX_SCHEMA = 1;
    /** Why no more profiles can be added, in the language in use. */
    public static String capReason() { return Lang.t("profiles.limit", MAX_PROFILES); }

    private final File dir;
    private final List<String> order = new ArrayList<>();
    /** Drivers that have been loaded, the latest first. */
    private final List<String> recent = new ArrayList<>();
    private String lastUsed;
    private boolean migrated;
    private final Consumer<String> warn;

    public ProfileStore(File dir) throws IOException { this(dir, line -> { }); }

    /** @param warn told, in a line for the log, when a damaged file is set aside */
    public ProfileStore(File dir, Consumer<String> warn) throws IOException {
        this.dir = dir;
        this.warn = warn;
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("can't create " + dir);
        loadIndex();
    }

    private File indexFile() { return new File(dir, "index.json"); }
    private File profileFile(String id) { return new File(dir, "profile-" + id + ".json"); }

    private void loadIndex() throws IOException {
        File f = indexFile();
        if (f.exists()) {
            String text = read(f);
            try { takeIndex(MiniJson.parseObject(text)); return; }
            catch (RuntimeException e) { setAside(f, e); }
        }
        findProfiles();
    }

    /** No usable index: list the profile files there are, oldest first. Nobody is the last used. */
    private void findProfiles() throws IOException {
        order.clear();
        recent.clear();
        lastUsed = null;
        migrated = false;
        File[] files = dir.listFiles((d, name) -> name.startsWith("profile-") && name.endsWith(".json"));
        if (files == null || files.length == 0) return;   // a first start
        java.util.Arrays.sort(files, java.util.Comparator.comparingLong(File::lastModified).thenComparing(File::getName));
        for (File p : files) order.add(p.getName().substring("profile-".length(), p.getName().length() - ".json".length()));
        migrated = true;
        warn.accept("no usable index: found " + order.size() + " profiles by their files");
        saveIndex();
    }

    private void takeIndex(Map<String, Object> m) throws IOException {
        order.clear();
        recent.clear();
        int schema = m.get("schema") instanceof Number ? ((Number) m.get("schema")).intValue() : 0;
        if (schema > INDEX_SCHEMA) throw new IOException("index schema " + schema + " is newer than this app");
        Object o = m.get("order");
        if (o instanceof List) for (Object id : (List<?>) o) {
            // an index entry whose file is gone is dropped, not fatal
            if (id instanceof String && profileFile((String) id).exists()) order.add((String) id);
        }
        lastUsed = (String) m.get("lastUsed");
        migrated = Boolean.TRUE.equals(m.get("migrated"));
        if (lastUsed != null && !order.contains(lastUsed)) lastUsed = null;
        Object r = m.get("recent");
        if (r instanceof List) for (Object id : (List<?>) r) {
            if (id instanceof String && order.contains(id) && !recent.contains(id)) recent.add((String) id);
        }
        else if (lastUsed != null) recent.add(lastUsed);   // saved before the list was kept
    }

    private void saveIndex() throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", INDEX_SCHEMA);
        m.put("order", new ArrayList<Object>(order));
        m.put("lastUsed", lastUsed);
        m.put("recent", new ArrayList<Object>(recent));
        m.put("migrated", migrated);
        write(indexFile(), MiniJson.write(m));
    }

    public synchronized List<Profile> list() throws IOException {
        List<Profile> out = new ArrayList<>();
        for (String id : new ArrayList<>(order)) {   // get() takes a damaged one out of it
            Profile p = get(id);
            if (p != null) out.add(p);
        }
        return out;
    }

    public synchronized int count() { return order.size(); }

    public synchronized boolean canAdd() { return order.size() < MAX_PROFILES; }

    /** The driver's Profile, or null when there is no such driver (any more). */
    public synchronized Profile get(String id) throws IOException {
        File f = profileFile(id);
        if (!f.exists()) { leaveOut(id); return null; }
        String text = read(f);
        try {
            Map<String, Object> m = MiniJson.parseObject(text);
            if (m.get("schema") instanceof Number && ((Number) m.get("schema")).intValue() > Profile.SCHEMA) throw new IOException(f.getName() + " is from a newer app");
            return Profile.fromMap(m);
        } catch (RuntimeException e) {
            setAside(f, e);
            leaveOut(id);
            return null;
        }
    }

    /** Rename a file that can't be understood, so that it is out of the way but can still be looked at. An earlier one is not written over. */
    private void setAside(File f, RuntimeException why) throws IOException {
        File to = new File(f.getPath() + ".damaged");
        for (int n = 2; to.exists(); n++) to = new File(f.getPath() + ".damaged" + n);
        Files.move(f.toPath(), to.toPath());
        warn.accept(f.getName() + " can't be read (" + why + "), kept as " + to.getName());
    }

    /** A driver whose file is gone is on no list any more. */
    private void leaveOut(String id) throws IOException {
        if (!order.remove(id)) return;
        recent.remove(id);
        if (id.equals(lastUsed)) lastUsed = null;
        saveIndex();
    }

    /**
     * Change one Profile: the saved copy is read, {@code what} is applied to it and it is saved, with no other writer in between. {@code what} runs
     * while the store is held, so it only sets values: whatever has to be asked of the car or the driver is asked first. One that throws saves nothing.
     * @return the Profile as now saved, or null when there is no such driver any more (nothing is saved, and the driver does not come back)
     */
    public synchronized Profile change(String id, Consumer<Profile> what) throws IOException {
        Profile p = get(id);
        if (p == null) return null;
        what.accept(p);
        save(p);
        return p;
    }

    /** Write the whole of a Profile: for this package, where a new one is made or one read under the same lock is written back. */
    synchronized void save(Profile p) throws IOException {
        write(profileFile(p.id), MiniJson.write(p.toMap()));
        if (!order.contains(p.id)) {
            if (order.size() >= MAX_PROFILES) {
                profileFile(p.id).delete();
                throw new IOException(capReason());
            }
            order.add(p.id);
            saveIndex();
        }
    }

    /** New profile, blank or copied from {@code copyFrom} (car settings and preferences, not keys or photo). */
    public synchronized Profile create(String name, Profile copyFrom) throws IOException {
        if (!canAdd()) throw new IOException(capReason());
        String id = UUID.randomUUID().toString().substring(0, 8);
        Profile p = copyFrom == null ? blank(id, name) : copyFrom.copyOf(id, name);
        save(p);
        if (lastUsed == null) { lastUsed = id; saveIndex(); }
        return p;
    }

    private static Profile blank(String id, String name) {
        Profile p = new Profile();
        p.id = id;
        p.name = name;
        return p;
    }

    /** Delete a profile; the last one can't be deleted. */
    public synchronized void delete(String id) throws IOException {
        if (!order.contains(id)) return;
        if (order.size() <= 1) throw new IOException(Lang.t("prefs.delete.cant"));
        order.remove(id);
        recent.remove(id);
        profileFile(id).delete();
        if (id.equals(lastUsed)) lastUsed = order.isEmpty() ? null : order.get(0);
        saveIndex();
    }

    public synchronized void reorder(List<String> newOrder) throws IOException {
        if (newOrder.size() != order.size() || !order.containsAll(newOrder)) {
            throw new IllegalArgumentException("order must contain exactly the existing profile ids");
        }
        order.clear();
        order.addAll(newOrder);
        saveIndex();
    }

    public synchronized String lastUsedId() { return lastUsed; }

    public synchronized void setLastUsed(String id) throws IOException {
        if (!order.contains(id)) throw new IllegalArgumentException("no such profile " + id);
        lastUsed = id;
        recent.remove(id);
        recent.add(0, id);
        saveIndex();
    }

    /** Up to {@code n} drivers, the latest loaded first; when fewer than that have been loaded, the rest follow in the drivers' own order. */
    public synchronized List<Profile> recentlyUsed(int n) throws IOException {
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>(recent);
        ids.addAll(order);
        List<Profile> out = new ArrayList<>();
        for (String id : ids) {
            if (out.size() >= n) break;
            Profile p = get(id);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** What has been used, to put back with {@link #restoreUsed}. */
    synchronized List<String> recentIds() { return new ArrayList<>(recent); }

    /** Put "last used" and the recently used list back as they were (Undo). Drivers deleted since are left out. */
    synchronized void restoreUsed(String last, List<String> used) throws IOException {
        if (last != null && order.contains(last)) lastUsed = last;
        recent.clear();
        for (String id : used) if (order.contains(id)) recent.add(id);
        saveIndex();
    }

    // ---- phones ---------------------------------------------------------------------------------

    /** The profile whose "your phone" is this Bluetooth address, or null. */
    public synchronized Profile findByPhone(String mac) throws IOException {
        if (mac == null) return null;
        for (Profile p : list()) if (mac.equalsIgnoreCase(p.phoneMac)) return p;
        return null;
    }

    // ---- migration ----------------------------------------------------------------------------

    public synchronized boolean hasMigrated() { return migrated; }

    /**
     * First launch after upgrade: turn the old single-user settings into a profile called
     * "Default" (spec 4.3). It ticks only what the old app managed, so loading it changes nothing
     * the old app wasn't already doing. Safe to call every launch; does nothing after the first.
     * @return the Default profile if this call created it, else null
     */
    public synchronized Profile migrateLegacy(LegacySettings legacy) throws IOException {
        if (migrated || !order.isEmpty()) { 
            if (!migrated) { migrated = true; saveIndex(); }
            return null;
        }
        Profile p = create(Lang.t("profile.default"), null);
        p.photo = null;
        // ADAS: tick only the alerts the old app was keeping off; value off. Systems it left alone stay unticked.
        for (Setting a : Alerts.ALL) {
            if (!legacy.killed(a)) continue;
            Profile.Entry e = p.entry(a.key);
            e.ticked = true;
            if (a == Setting.ADAS_LANE) e.config.put("mode", "off"); else e.config.put("on", Boolean.FALSE);
        }
        // seat fans: old app only acted when either seat was set above Off
        if (legacy.seatFan(true) != 0 || legacy.seatFan(false) != 0) {
            Profile.Entry e = p.entry(Setting.SEAT_CLIMATE.key);
            e.ticked = true;
            e.config.put("driverVent", fanName(legacy.seatFan(true)));
            e.config.put("passengerVent", fanName(legacy.seatFan(false)));
        }
        save(p);
        lastUsed = p.id;
        migrated = true;
        saveIndex();
        return p;
    }

    private static String fanName(int level) { return level == 2 ? "high" : level == 1 ? "low" : "off"; }

    /** What the old single-user app had saved; the Android side fills this from SharedPreferences. */
    public interface LegacySettings {
        /** Was this Alert kept off? */
        boolean killed(Setting alert);
        /** Seat fan level: 0 off, 1 low, 2 high. */
        int seatFan(boolean driver);
    }

    // ---- file helpers -------------------------------------------------------------------------

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File f, String s) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();   // on the disk before the rename: the car cuts the power without asking
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
