package dev.horizon.s9;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The game versions this app can install. Today the engine implements exactly one (26.3) and
 * refuses any other JAR, so the dropdown has one row: it is still a dropdown, so a second version
 * is a one-line change here and nothing in the UI needs to know.
 */
final class Versions {
    static final class Entry {
        final String id;
        final String note;
        final long downloadBytes;

        Entry(String id, String note, long downloadBytes) {
            this.id = id;
            this.note = note;
            this.downloadBytes = downloadBytes;
        }

        String label() {
            return id + (note.isEmpty() ? "" : "  \u00b7  " + note);
        }
    }

    private static final List<Entry> ALL = Collections.singletonList(
            new Entry("26.3", "this engine's version", 150L * 1024 * 1024));

    private Versions() {}

    static List<Entry> all() {
        return new ArrayList<>(ALL);
    }

    static Entry byId(String id) {
        for (Entry entry : ALL) if (entry.id.equals(id)) return entry;
        return ALL.get(0);
    }

    static String selectedId(Context c) {
        String stored = prefs(c).getString("game_version", "");
        return stored == null || stored.isEmpty() ? ALL.get(0).id : byId(stored).id;
    }

    static Entry selected(Context c) {
        return byId(selectedId(c));
    }

    static void select(Context c, String id) {
        prefs(c).edit().putString("game_version", byId(id).id).apply();
    }

    /** `files/installed-<version>.ok`; the old single `installed-v2.ok` still counts for 26.3. */
    static File marker(Context c, String id) {
        return new File(Bin.files(c), "installed-" + id + ".ok");
    }

    static boolean installed(Context c, String id) {
        boolean resources = new File(Bin.resources(c), "horizon-resources.json").isFile();
        if (!resources) return false;
        if (marker(c, id).isFile()) return true;
        return "26.3".equals(id) && new File(Bin.files(c), "installed-v2.ok").isFile();
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("horizon", Context.MODE_PRIVATE);
    }
}
