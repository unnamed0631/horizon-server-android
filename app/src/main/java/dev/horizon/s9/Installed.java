package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * What the browser installed into one server, in `<server>/mod-browser.json`: enough to say
 * "Installed", to show the Installed list, and to remove the right file. The files themselves stay
 * where the engine reads them.
 */
final class Installed {
    static final class Record {
        String source = "";
        String kind = "";
        String id = "";
        String title = "";
        String version = "";
        /** Relative to the server folder. */
        String path = "";
        /** What the port check said, for a Java mod ("Partly: …"). */
        String note = "";
        long at;
    }

    private Installed() {}

    static File store(Context c, String slug) {
        return new File(Bin.serverDir(c, slug), "mod-browser.json");
    }

    static List<Record> load(Context c, String slug) {
        List<Record> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(Toml.read(store(c, slug)));
            JSONArray array = root.optJSONArray("installed");
            if (array == null) return out;
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) continue;
                Record r = new Record();
                r.source = o.optString("source", "");
                r.kind = o.optString("kind", "");
                r.id = o.optString("id", "");
                r.title = o.optString("title", r.id);
                r.version = o.optString("version", "");
                r.path = o.optString("path", "");
                r.note = o.optString("note", "");
                r.at = o.optLong("at", 0);
                out.add(r);
            }
        } catch (Exception ignored) {
            // No store yet (or an unreadable one): nothing is installed as far as the page knows.
        }
        return out;
    }

    static void save(Context c, String slug, List<Record> records) {
        JSONArray array = new JSONArray();
        for (Record r : records) {
            JSONObject o = new JSONObject();
            try {
                o.put("source", r.source);
                o.put("kind", r.kind);
                o.put("id", r.id);
                o.put("title", r.title);
                o.put("version", r.version);
                o.put("path", r.path);
                o.put("note", r.note);
                o.put("at", r.at);
            } catch (Exception ignored) {
                // Every field is a string or a long: this cannot fail.
            }
            array.put(o);
        }
        try {
            JSONObject root = new JSONObject();
            root.put("installed", array);
            Toml.write(store(c, slug), root.toString(2));
        } catch (Exception ignored) {
            // A store that cannot be written only costs the "Installed" badge.
        }
    }

    static Record find(List<Record> records, Catalog.Source source, String id) {
        for (Record r : records) {
            if (r.id.equals(id) && r.source.equalsIgnoreCase(source.name())) return r;
        }
        return null;
    }
}
