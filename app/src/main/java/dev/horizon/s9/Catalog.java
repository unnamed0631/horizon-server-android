package dev.horizon.s9;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The mod browser's model and its two sources: Horizon's registry (`index.json`) and Modrinth's
 * v2 API. Data only — the page draws it, {@link Install} acts on it.
 *
 * A server is not a launcher: it runs Horizon content (`.hmod` content mods, ported Java content,
 * resource packs it hands to players, data packs in its world). Things that need a client — shader
 * packs — are not offered here.
 */
final class Catalog {
    static final String GAME = "26.3";
    static final String REGISTRY = "https://horizon-rust.github.io/horizon-mods/index.json";
    static final String RATINGS = "https://playhorizon.dev/api/mods/ratings";
    static final String MODRINTH = "https://api.modrinth.com/v2";

    private Catalog() {}

    enum Kind {
        MOD("Mods"),
        MODPACK("Modpacks"),
        RESOURCE_PACK("Resource packs"),
        DATA_PACK("Data packs");

        final String label;

        Kind(String label) {
            this.label = label;
        }

        static Kind[] tabs() {
            return new Kind[]{MOD, MODPACK, RESOURCE_PACK, DATA_PACK};
        }

        String noun() {
            return label.toLowerCase(Locale.ROOT);
        }
    }

    enum Source {
        HORIZON("Horizon"),
        MODRINTH("Modrinth"),
        CURSEFORGE("CurseForge");

        final String label;

        Source(String label) {
            this.label = label;
        }

        static Source[] usable() {
            return new Source[]{HORIZON, MODRINTH};
        }
    }

    enum Support {
        WORKS("Works"),
        PARTLY("Partly"),
        UNKNOWN("Checked on install"),
        NO("Doesn't run");

        final String label;

        Support(String label) {
            this.label = label;
        }
    }

    static final class FileRef {
        String url = "";
        String name = "";
        long size;
        String sha512 = "";
        String sha256 = "";
        boolean primary;
    }

    static final class Version {
        String id = "";
        String number = "";
        String published = "";
        final List<String> games = new ArrayList<>();
        final List<String> loaders = new ArrayList<>();
        final List<FileRef> files = new ArrayList<>();
        String changelog = "";

        FileRef file() {
            for (FileRef f : files) if (f.primary) return f;
            return files.isEmpty() ? null : files.get(0);
        }
    }

    static final class Project {
        Source source;
        Kind kind;
        String id = "";
        String slug = "";
        String title = "";
        String summary = "";
        String author = "";
        String license = "";
        String page = "";
        String icon = "";
        String sourceUrl = "";
        String body = "";
        long downloads;
        long follows;
        float rating;
        int ratingCount;
        final List<String> games = new ArrayList<>();
        final List<String> loaders = new ArrayList<>();
        final List<Version> versions = new ArrayList<>();

        Support support() {
            return Catalog.support(this);
        }

        String authorLine() {
            return author.isEmpty() ? source.label : author + "  \u00b7  " + source.label;
        }

        /** The version to install: made for this game, else the newest one the source lists. */
        Version best() {
            for (Version v : versions) if (v.games.contains(GAME)) return v;
            for (Version v : versions) if (v.games.isEmpty()) return v;
            return versions.isEmpty() ? null : versions.get(0);
        }

        boolean forThisGame() {
            if (games.contains(GAME)) return true;
            Version best = best();
            return best != null && best.games.contains(GAME);
        }
    }

    /** How well `p` runs on this server. */
    static Support support(Project p) {
        boolean version = p.forThisGame();
        switch (p.kind) {
            case MOD:
                if (p.source == Source.HORIZON) return version ? Support.WORKS : Support.NO;
                // Modrinth: a Java mod is carried over on install; the verdict comes from the
                // port check then, so promise nothing here. A 1.21+ jar is upgraded by the port.
                return version ? Support.UNKNOWN : Support.PARTLY;
            case RESOURCE_PACK:
                return version ? Support.WORKS : Support.PARTLY;
            case DATA_PACK:
                return Support.PARTLY;
            case MODPACK:
            default:
                if (p.source == Source.HORIZON) return version ? Support.WORKS : Support.NO;
                return Support.NO;
        }
    }

    static String reason(Project p) {
        switch (support(p)) {
            case WORKS:
                return "";
            case UNKNOWN:
                return "Ports into Horizon content on install; the page says what it leaves out.";
            case PARTLY:
                if (p.kind == Kind.MOD) {
                    return "Built for another version; the port upgrades what it can, and the check "
                            + "says what it leaves out.";
                }
                if (p.kind == Kind.DATA_PACK) {
                    return "Functions, function tags, predicates and item modifiers run; recipes, "
                            + "loot tables, advancements and worldgen don't yet.";
                }
                return "Built for another game version: it loads with a compatibility warning.";
            case NO:
            default:
                if (p.kind == Kind.MODPACK && p.source == Source.MODRINTH) {
                    return "A Java modpack needs the desktop launcher's port pipeline; this server "
                            + "can't turn its mods into runnable content.";
                }
                return "Made for Minecraft " + (p.games.isEmpty() ? "another version" : p.games.get(0))
                        + ", not " + GAME + ".";
        }
    }

    // ---- Horizon registry -------------------------------------------------

    /** `index.json`: projects with their versions and files, plus the author's ratings. */
    static List<Project> parseRegistry(String json, Map<String, float[]> ratings) {
        List<Project> out = new ArrayList<>();
        JSONObject root;
        try {
            root = new JSONObject(json);
        } catch (Exception e) {
            return out;
        }
        if (root.optInt("schema", 1) > 1) return out;
        JSONArray projects = root.optJSONArray("projects");
        if (projects == null) return out;
        for (int i = 0; i < projects.length(); i++) {
            JSONObject o = projects.optJSONObject(i);
            if (o == null) continue;
            Kind kind = horizonKind(o.optString("kind", ""));
            if (kind == null) continue;
            Project p = new Project();
            p.source = Source.HORIZON;
            p.kind = kind;
            p.id = o.optString("id", "");
            p.slug = p.id;
            p.title = o.optString("name", p.id);
            p.summary = o.optString("summary", "");
            p.body = o.optString("description", "");
            p.author = join(o.optJSONArray("authors"));
            p.license = o.optString("license", "");
            p.sourceUrl = o.optString("source", "");
            p.icon = o.optString("icon", "");
            p.downloads = o.optLong("downloads", 0);
            p.page = "https://playhorizon.dev/mods/" + p.id;
            JSONArray versions = o.optJSONArray("versions");
            if (versions != null) {
                for (int v = 0; v < versions.length(); v++) {
                    JSONObject vo = versions.optJSONObject(v);
                    if (vo == null) continue;
                    Version version = new Version();
                    version.number = vo.optString("version", "");
                    version.id = p.id + "@" + version.number;
                    version.published = vo.optString("published", "");
                    version.changelog = vo.optString("changelog", "");
                    String game = vo.optString("game", "");
                    if (!game.isEmpty()) version.games.add(game);
                    JSONObject file = vo.optJSONObject("file");
                    if (file != null) {
                        FileRef f = new FileRef();
                        f.url = file.optString("url", "");
                        f.name = file.optString("name", "");
                        f.size = file.optLong("size", 0);
                        f.sha256 = file.optString("sha256", "");
                        f.primary = true;
                        version.files.add(f);
                    }
                    if (!version.files.isEmpty()) p.versions.add(version);
                }
            }
            if (!p.versions.isEmpty()) p.games.add(p.versions.get(0).games.isEmpty() ? ""
                    : p.versions.get(0).games.get(0));
            if (ratings != null) {
                float[] r = ratings.get(p.id);
                if (r != null) {
                    p.rating = r[0];
                    p.ratingCount = (int) r[1];
                }
            }
            out.add(p);
        }
        return out;
    }

    private static Kind horizonKind(String kind) {
        switch (kind) {
            case "mod":
                return Kind.MOD;
            case "resourcepack":
                return Kind.RESOURCE_PACK;
            case "modpack":
                return Kind.MODPACK;
            // native mods are compiled into the game binary; shaders need a client that draws.
            default:
                return null;
        }
    }

    /** `{"projects": {"<id>": {"average": 4.7, "count": 38}}}`. */
    static Map<String, float[]> parseRatings(String json) {
        Map<String, float[]> out = new LinkedHashMap<>();
        try {
            JSONObject projects = new JSONObject(json).optJSONObject("projects");
            if (projects == null) return out;
            for (java.util.Iterator<String> it = projects.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject r = projects.optJSONObject(id);
                if (r == null) continue;
                double average = r.optDouble("average", 0);
                int count = r.optInt("count", 0);
                if (average >= 1 && average <= 5 && count > 0) {
                    out.put(id, new float[]{(float) average, count});
                }
            }
        } catch (Exception ignored) {
            // No ratings: the rows show downloads only, as the launcher does.
        }
        return out;
    }

    // ---- Modrinth ---------------------------------------------------------

    static String searchUrl(String text, Kind kind, boolean onlyWorking, int offset,
                            String sort) {
        String type = kind == Kind.RESOURCE_PACK ? "resourcepack"
                : kind == Kind.DATA_PACK ? "datapack"
                : kind == Kind.MODPACK ? "modpack" : "mod";
        List<String> facets = new ArrayList<>();
        facets.add("[\"project_type:" + type + "\"]");
        if (onlyWorking) facets.add("[\"versions:" + GAME + "\"]");
        if (kind == Kind.MOD) {
            facets.add("[\"categories:fabric\",\"categories:neoforge\",\"categories:forge\",\"categories:quilt\"]");
        }
        return MODRINTH + "/search?query=" + enc(text)
                + "&limit=20&offset=" + offset
                + "&index=" + enc(sort)
                + "&facets=" + enc("[" + String.join(",", facets) + "]");
    }

    static List<Project> parseModrinthSearch(String json, Kind kind) {
        List<Project> out = new ArrayList<>();
        try {
            JSONArray hits = new JSONObject(json).optJSONArray("hits");
            if (hits == null) return out;
            for (int i = 0; i < hits.length(); i++) {
                JSONObject o = hits.optJSONObject(i);
                if (o == null) continue;
                Project p = new Project();
                p.source = Source.MODRINTH;
                p.kind = kind;
                p.id = o.optString("project_id", "");
                p.slug = o.optString("slug", p.id);
                p.title = o.optString("title", p.slug);
                p.summary = o.optString("description", "");
                p.author = o.optString("author", "");
                p.downloads = o.optLong("downloads", 0);
                p.follows = o.optLong("follows", 0);
                p.icon = o.optString("icon_url", "");
                p.license = o.optString("license", "");
                p.page = "https://modrinth.com/" + (kind == Kind.DATA_PACK ? "datapack/" : "mod/")
                        + p.slug;
                JSONArray games = o.optJSONArray("versions");
                if (games != null) for (int g = 0; g < games.length(); g++) {
                    p.games.add(games.optString(g, ""));
                }
                JSONArray categories = o.optJSONArray("categories");
                if (categories != null) for (int g = 0; g < categories.length(); g++) {
                    p.loaders.add(categories.optString(g, ""));
                }
                out.add(p);
            }
        } catch (Exception ignored) {
            // A search that can't be read shows the source's error instead.
        }
        return out;
    }

    /** The project page: the README body, the source link, the licence. */
    static void finishModrinthProject(String json, Project p) {
        try {
            JSONObject o = new JSONObject(json);
            p.body = o.optString("body", "");
            p.sourceUrl = o.optString("source_url", "");
            if (p.sourceUrl.isEmpty()) p.sourceUrl = o.optString("issues_url", "");
            p.license = o.optString("license", p.license);
            if (p.icon.isEmpty()) p.icon = o.optString("icon_url", "");
            p.title = o.optString("title", p.title);
            p.summary = o.optString("description", p.summary);
            p.downloads = o.optLong("downloads", p.downloads);
            p.follows = o.optLong("follows", p.follows);
            p.page = "https://modrinth.com/" + (p.kind == Kind.DATA_PACK ? "datapack/" : "mod/")
                    + p.slug;
        } catch (Exception ignored) {
            // Keep what the search gave.
        }
    }

    static String versionsUrl(String projectId) {
        return MODRINTH + "/project/" + enc(projectId) + "/version?game_versions="
                + enc("[\"" + GAME + "\"]");
    }

    static String allVersionsUrl(String projectId) {
        return MODRINTH + "/project/" + enc(projectId) + "/version";
    }

    static List<Version> parseModrinthVersions(String json) {
        List<Version> out = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) continue;
                Version v = new Version();
                v.id = o.optString("id", "");
                v.number = o.optString("version_number", o.optString("name", ""));
                v.published = o.optString("date_published", "");
                v.changelog = o.optString("changelog", "");
                JSONArray games = o.optJSONArray("game_versions");
                if (games != null) for (int g = 0; g < games.length(); g++) {
                    v.games.add(games.optString(g, ""));
                }
                JSONArray loaders = o.optJSONArray("loaders");
                if (loaders != null) for (int g = 0; g < loaders.length(); g++) {
                    v.loaders.add(loaders.optString(g, ""));
                }
                JSONArray files = o.optJSONArray("files");
                if (files != null) for (int f = 0; f < files.length(); f++) {
                    JSONObject fo = files.optJSONObject(f);
                    if (fo == null) continue;
                    FileRef file = new FileRef();
                    file.url = fo.optString("url", "");
                    file.name = fo.optString("filename", "");
                    file.size = fo.optLong("size", 0);
                    file.primary = fo.optBoolean("primary", false);
                    JSONObject hashes = fo.optJSONObject("hashes");
                    if (hashes != null) {
                        file.sha512 = hashes.optString("sha512", "");
                        file.sha256 = hashes.optString("sha256", "");
                    }
                    if (!file.url.isEmpty()) v.files.add(file);
                }
                if (!v.files.isEmpty()) out.add(v);
            }
        } catch (Exception ignored) {
            // No versions: show the reason from the caller.
        }
        return out;
    }

    /** Picks the file for this game from a version list, newest first. */
    static Version bestModrinth(List<Version> versions) {
        for (Version v : versions) if (v.games.contains(GAME) && v.file() != null) return v;
        for (Version v : versions) if (v.file() != null) return v;
        return null;
    }

    // ---- helpers ----------------------------------------------------------

    private static String join(JSONArray array) {
        if (array == null) return "";
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String s = array.optString(i, "");
            if (!s.isEmpty()) parts.add(s);
        }
        return String.join(", ", parts);
    }

    static String enc(String value) {
        try {
            return java.net.URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    static String hits(String json) {
        try {
            return String.valueOf(new JSONObject(json).optInt("total_hits", 0));
        } catch (Exception e) {
            return "0";
        }
    }

    static List<Project> sorted(List<Project> projects, String sort) {
        List<Project> out = new ArrayList<>(projects);
        if ("downloads".equals(sort)) {
            Collections.sort(out, (a, b) -> Long.compare(b.downloads, a.downloads));
        } else if ("newest".equals(sort)) {
            // The registry lists newest first per project; leave the source's order.
        }
        return out;
    }
}
