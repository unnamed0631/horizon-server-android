package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Browse, install, and remove content for one server. */
final class Mods {
    private Mods() {}

    static JSONArray installed(Context c, String slug) {
        JSONArray out = new JSONArray();
        for (Installed.Record record : Installed.load(c, slug)) {
            JSONObject entry = new JSONObject();
            try {
                entry.put("id", record.id);
                entry.put("name", record.title);
                entry.put("version", record.version);
                entry.put("kind", record.kind.toLowerCase(Locale.ROOT));
                entry.put("source", record.source.toLowerCase(Locale.ROOT));
                entry.put("fileName", record.path == null ? "" : new File(record.path).getName());
                entry.put("path", record.path == null ? "" : record.path);
            } catch (Exception ignored) {
                // One bad record must not hide the rest.
            }
            out.put(entry);
        }
        return out;
    }

    /** The cached Horizon index, filtered by `query`; an empty query returns everything. */
    static JSONObject registry(Context c, String slug, String query) throws Exception {
        List<Catalog.Project> all = Catalog.parseRegistry(index(c), ratings(c));
        List<Catalog.Project> hits = new ArrayList<>();
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (Catalog.Project project : all) {
            if (needle.isEmpty()
                    || project.title.toLowerCase(Locale.ROOT).contains(needle)
                    || project.slug.toLowerCase(Locale.ROOT).contains(needle)
                    || project.summary.toLowerCase(Locale.ROOT).contains(needle)) {
                hits.add(project);
            }
        }
        return payload(c, slug, hits.size(), hits);
    }

    /** One Modrinth page. */
    static JSONObject search(Context c, String slug, String query, String kindName, String source,
                             int offset) throws Exception {
        Catalog.Kind kind = kind(kindName);
        String json = Net.get(Catalog.searchUrl(query == null ? "" : query, kind, false,
                Math.max(0, offset), "relevance"));
        List<Catalog.Project> found = Catalog.parseModrinthSearch(json, kind);
        int total;
        try {
            total = Integer.parseInt(Catalog.hits(json));
        } catch (Exception e) {
            total = found.size();
        }
        return payload(c, slug, total, found);
    }

    static void install(Context c, String slug, JSONObject projectJson) throws Exception {
        Catalog.Project project = project(projectJson);
        if (project.id.isEmpty()) throw new IllegalArgumentException("no project id");
        if (project.kind == Catalog.Kind.MODPACK
                && project.source == Catalog.Source.MODRINTH) {
            throw new IllegalArgumentException(
                    "A Modrinth modpack needs the desktop port pipeline and cannot run here.");
        }
        List<Catalog.Project> registry = Catalog.parseRegistry(index(c), ratings(c));
        if (project.source == Catalog.Source.HORIZON) {
            for (Catalog.Project full : registry) {
                if (full.id.equals(project.id)) {
                    project = full;
                    break;
                }
            }
        }
        Install.run(c, slug, project, registry, (text, percent) -> {});
        Log.add(slug, "-- installed " + project.title);
    }

    static void remove(Context c, String slug, String id, String source) throws Exception {
        List<Installed.Record> records = Installed.load(c, slug);
        Installed.Record target = null;
        for (Installed.Record record : records) {
            if (record.id.equals(id)
                    && (source == null || source.isEmpty()
                    || record.source.equalsIgnoreCase(source))) {
                target = record;
                break;
            }
        }
        if (target == null) throw new IllegalArgumentException("nothing installed with that id");
        if (target.path != null && !target.path.isEmpty()) {
            File file = new File(Bin.serverDir(c, slug), target.path);
            Install.deleteTree(file);
        }
        records.remove(target);
        Installed.save(c, slug, records);
        Log.add(slug, "-- removed " + target.title);
    }

    static void importFile(Context c, String slug, String path) throws Exception {
        File source = new File(path);
        if (!source.isFile()) throw new IllegalArgumentException("The picked file is gone.");
        String name = source.getName();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".hmod")) {
            throw new IllegalArgumentException("A Horizon mod is a .hmod file.");
        }
        File dir = new File(Bin.serverDir(c, slug), "horizon-mods");
        dir.mkdirs();
        File target = FileOps.unique(dir, name);
        copy(source, target);
        String id = name.substring(0, name.length() - 5);
        ModList.setEnabled(ModList.file(c, slug), id, true);
        List<Installed.Record> records = Installed.load(c, slug);
        Installed.Record record = new Installed.Record();
        record.source = "IMPORTED";
        record.kind = "MOD";
        record.id = id;
        record.title = id;
        record.path = "horizon-mods/" + target.getName();
        record.at = System.currentTimeMillis();
        records.add(record);
        Installed.save(c, slug, records);
        Log.add(slug, "-- imported " + target.getName());
    }

    private static JSONObject payload(Context c, String slug, int total,
                                      List<Catalog.Project> projects) throws Exception {
        JSONObject value = new JSONObject();
        value.put("total", total);
        JSONArray results = new JSONArray();
        List<Installed.Record> installed = Installed.load(c, slug);
        for (Catalog.Project project : projects) {
            JSONObject result = new JSONObject();
            result.put("id", project.id);
            result.put("slug", project.slug);
            result.put("name", project.title);
            result.put("summary", project.summary);
            result.put("author", project.author);
            result.put("downloads", project.downloads);
            result.put("kind", project.kind.name().toLowerCase(Locale.ROOT));
            result.put("source", project.source.name().toLowerCase(Locale.ROOT));
            Catalog.Version best = project.best();
            result.put("version", best == null ? "" : best.number);
            Installed.Record record = Installed.find(installed, project.source, project.id);
            result.put("installed", record != null);
            result.put("blocked", Catalog.support(project) == Catalog.Support.NO);
            result.put("reason", Catalog.reason(project));
            result.put("page", project.page);
            results.put(result);
        }
        value.put("results", results);
        return value;
    }

    private static Catalog.Project project(JSONObject json) {
        Catalog.Project project = new Catalog.Project();
        project.id = json.optString("id", "");
        project.slug = json.optString("slug", project.id);
        project.title = json.optString("name", project.id);
        project.summary = json.optString("summary", "");
        project.author = json.optString("author", "");
        project.page = json.optString("page", "");
        String kind = json.optString("kind", "mod");
        project.kind = kind(kind);
        String source = json.optString("source", "modrinth");
        project.source = "horizon".equalsIgnoreCase(source)
                ? Catalog.Source.HORIZON
                : "curseforge".equalsIgnoreCase(source)
                ? Catalog.Source.CURSEFORGE
                : Catalog.Source.MODRINTH;
        return project;
    }

    private static Catalog.Kind kind(String name) {
        String value = name == null ? "mod" : name.toLowerCase(Locale.ROOT);
        switch (value) {
            case "modpack":
                return Catalog.Kind.MODPACK;
            case "resource_pack":
            case "resourcepack":
            case "resource pack":
                return Catalog.Kind.RESOURCE_PACK;
            case "data_pack":
            case "datapack":
            case "data pack":
                return Catalog.Kind.DATA_PACK;
            default:
                return Catalog.Kind.MOD;
        }
    }

    private static String index(Context c) throws Exception {
        File cache = new File(c.getCacheDir(), "horizon-index.json");
        if (cache.isFile() && System.currentTimeMillis() - cache.lastModified() < 600_000) {
            return Toml.read(cache);
        }
        String text = Net.get(Catalog.REGISTRY);
        try {
            Toml.write(cache, text);
        } catch (Exception ignored) {
            // A cache that cannot be written only costs a fetch next time.
        }
        return text;
    }

    private static java.util.Map<String, float[]> ratings(Context c) {
        java.util.Map<String, float[]> out = new HashMap<>();
        try {
            File cache = new File(c.getCacheDir(), "horizon-ratings.json");
            String text;
            if (cache.isFile() && System.currentTimeMillis() - cache.lastModified() < 600_000) {
                text = Toml.read(cache);
            } else {
                text = Net.get(Catalog.RATINGS);
                Toml.write(cache, text);
            }
            out.putAll(Catalog.parseRatings(text));
        } catch (Exception ignored) {
            // Downloads only, as the launcher does when the ratings service is down.
        }
        return out;
    }

    private static void copy(File source, File target) throws Exception {
        try (InputStream in = new FileInputStream(source);
             OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }
}
