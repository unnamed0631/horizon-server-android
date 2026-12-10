package dev.horizon.s9;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Installs one browser entry into a server, the way the desktop launcher does it: the file is
 * downloaded over HTTPS and checked against its hash, a Java mod is run through
 * `horizon-port-pack check` and its carry copied to `horizon-mods/<id>/`, a Horizon `.hmod` is
 * copied and turned on, a resource pack becomes the pack this server serves, a data pack goes into
 * the world's `datapacks/`, and a Horizon modpack installs the mods it lists.
 */
final class Install {
    interface Progress {
        void step(String text, int percent);
    }

    private Install() {}

    static void run(Context c, String slug, Catalog.Project project,
                    List<Catalog.Project> registry, Progress progress) throws Exception {
        progress.step("Reading versions\u2026", 2);
        Catalog.Version version = project.source == Catalog.Source.MODRINTH
                ? Catalog.bestModrinth(Catalog.parseModrinthVersions(
                Net.get(Catalog.versionsUrl(project.id))))
                : project.best();
        if (version == null || version.file() == null) {
            throw new IllegalStateException("the source lists no file for Minecraft " + Catalog.GAME);
        }
        Catalog.FileRef file = version.file();
        File dir = new File(c.getCacheDir(), "browser/" + slug);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File jar = new File(dir, safe(file.name.isEmpty() ? project.id + ".bin" : file.name));
        progress.step("Downloading " + jar.getName() + "\u2026", 5);
        Net.download(file, jar, pct -> progress.step("Downloading " + pct + "%",
                5 + pct * 65 / 100));

        String path;
        String note = "";
        if (project.kind == Catalog.Kind.RESOURCE_PACK) {
            progress.step("Checking the pack\u2026", 75);
            requireEntry(jar, "pack.mcmeta");
            File dest = Packs.file(c, slug);
            //noinspection ResultOfMethodCallIgnored
            dest.getParentFile().mkdirs();
            copy(jar, dest);
            path = Packs.DIR + "/" + Packs.NAME;
            // A local pack needs a LAN address to be useful; if there is none the config screen
            // writes the URL at the next start, when the phone may be on Wi-Fi.
            if (Packs.url(slug) != null) {
                File toml = new File(Bin.serverDir(c, slug), "server.toml");
                String text = Toml.read(toml);
                if (!text.isEmpty()) {
                    boolean required = Toml.getBool(text, "properties", "require-resource-pack",
                            false);
                    Toml.write(toml, Packs.write(c, slug, text, true, "", required));
                }
            } else {
                note = "Join Wi-Fi before starting: the pack URL is written at start.";
            }
        } else if (project.kind == Catalog.Kind.DATA_PACK) {
            progress.step("Checking the pack\u2026", 75);
            requireEntry(jar, "pack.mcmeta");
            String world = Toml.get(Toml.read(new File(Bin.serverDir(c, slug), "server.toml")),
                    "world", "name");
            if (world.isEmpty()) world = "world";
            // Creating the world folder before the game has would look like a broken world.
            if (!new File(Bin.serverDir(c, slug), world).isDirectory()) {
                throw new IllegalStateException("start the server once so the \"" + world
                        + "\" world exists, then install the data pack");
            }
            File dest = new File(Bin.serverDir(c, slug), world + "/datapacks");
            //noinspection ResultOfMethodCallIgnored
            dest.mkdirs();
            File target = new File(dest, jar.getName());
            copy(jar, target);
            path = world + "/datapacks/" + target.getName();
            note = "Partly: functions, tags, predicates and item modifiers run.";
        } else if (project.kind == Catalog.Kind.MODPACK) {
            progress.step("Reading the modpack\u2026", 70);
            path = installModpack(c, slug, jar, registry, progress);
            note = "Its mods were installed one by one; client overrides are skipped.";
        } else if (project.source == Catalog.Source.HORIZON) {
            progress.step("Installing the mod\u2026", 80);
            File dest = new File(Bin.serverDir(c, slug), "horizon-mods");
            //noinspection ResultOfMethodCallIgnored
            dest.mkdirs();
            // Keep the registry's own file name. The engine loads content mods in file-name
            // order, so renaming <id>-<version>.hmod to <id>.hmod can reorder the registries
            // and make the server's content identity differ from the PC client's.
            String name = jar.getName();
            if (!name.toLowerCase(Locale.ROOT).endsWith(".hmod")) {
                name = project.id + ".hmod";
            }
            File target = new File(dest, name);
            removePrevious(c, slug, project);
            copy(jar, target);
            ModList.setEnabled(ModList.file(c, slug), project.id, true);
            path = "horizon-mods/" + target.getName();
        } else {
            // A Java mod: carried over into a folder content mod by the launcher's own tool.
            progress.step("Porting the mod (this reads its jar)\u2026", 78);
            File out = new File(c.getCacheDir(), "port/" + safe(project.id) + "-"
                    + System.currentTimeMillis());
            StringBuilder log = new StringBuilder();
            int code = Bin.run(Bin.portCheck(c, jar, out), line -> {
                log.append(line).append('\n');
                Log.add(slug, line);
            });
            File report = new File(out, "check.json");
            if (code != 0 || !report.isFile()) {
                throw new IllegalStateException("the port tool failed: "
                        + (log.length() == 0 ? "no output" : lastLine(log.toString())));
            }
            JSONObject check = new JSONObject(Toml.read(report));
            String verdict = check.optString("verdict", "no");
            String summary = check.optString("summary", "");
            if ("no".equalsIgnoreCase(verdict)) {
                throw new IllegalStateException("this mod doesn't run: " + summary);
            }
            String modId = check.optString("mod_id", project.id);
            File carry = new File(out, "carry");
            File dest = new File(Bin.serverDir(c, slug), "horizon-mods/" + safe(modId));
            deleteTree(dest);
            copyTree(carry, dest);
            ModList.setEnabled(ModList.file(c, slug), modId, true);
            path = "horizon-mods/" + safe(modId);
            note = ("works".equalsIgnoreCase(verdict) ? "Works" : "Partly") + ": " + summary;
            deleteTree(out);
        }

        progress.step("Recording\u2026", 96);
        List<Installed.Record> records = Installed.load(c, slug);
        records.removeIf(r -> r.id.equals(project.id)
                && r.source.equalsIgnoreCase(project.source.name()));
        Installed.Record record = new Installed.Record();
        record.source = project.source.name();
        record.kind = project.kind.name();
        record.id = project.id;
        record.title = project.title;
        record.version = version.number;
        record.path = path;
        record.note = note;
        record.at = System.currentTimeMillis();
        records.add(record);
        Installed.save(c, slug, records);
        progress.step("Installed", 100);
        //noinspection ResultOfMethodCallIgnored
        jar.delete();
    }

    /**
     * Deletes the previous file/folder for a Horizon mod before installing another version.
     * One copy per mod keeps the engine's file-name order and registry IDs stable.
     */
    private static void removePrevious(Context c, String slug, Catalog.Project project) {
        for (Installed.Record record : Installed.load(c, slug)) {
            if (!record.id.equals(project.id)
                    || !record.source.equalsIgnoreCase(project.source.name())) {
                continue;
            }
            if (record.path != null && record.path.startsWith("horizon-mods/")) {
                deleteTree(new File(Bin.serverDir(c, slug), record.path));
            }
        }
    }

    /** A Horizon `.hpack`: the mods it lists, each checked against the registry's index. */
    private static String installModpack(Context c, String slug, File pack,
                                         List<Catalog.Project> registry,
                                         Progress progress) throws Exception {
        String manifest = readEntry(pack, "horizon-modpack.toml");
        if (manifest == null) throw new IllegalStateException("the modpack has no manifest");
        List<String[]> mods = modpackMods(manifest);
        if (mods.isEmpty()) throw new IllegalStateException("the modpack lists no mods");
        int index = 0;
        for (String[] mod : mods) {
            index++;
            String id = mod[0];
            String version = mod[1];
            Catalog.Project project = null;
            Catalog.Version chosen = null;
            for (Catalog.Project p : registry) {
                if (!p.id.equals(id)) continue;
                project = p;
                for (Catalog.Version v : p.versions) if (v.number.equals(version)) chosen = v;
                break;
            }
            if (project == null || chosen == null || chosen.file() == null) {
                throw new IllegalStateException("the index doesn't list " + id + " " + version);
            }
            progress.step("Mod " + index + "/" + mods.size() + ": " + project.title,
                    70 + index * 25 / mods.size());
            File jar = new File(c.getCacheDir(), "browser/" + slug + "/" + selected(project));
            Net.download(chosen.file(), jar, null);
            File dest = new File(Bin.serverDir(c, slug), "horizon-mods");
            //noinspection ResultOfMethodCallIgnored
            dest.mkdirs();
            String name = jar.getName();
            if (!name.toLowerCase(Locale.ROOT).endsWith(".hmod")) name = id + ".hmod";
            removePrevious(c, slug, project);
            copy(jar, new File(dest, name));
            ModList.setEnabled(ModList.file(c, slug), id, true);
            //noinspection ResultOfMethodCallIgnored
            jar.delete();
        }
        return "";
    }

    private static String selected(Catalog.Project p) {
        Catalog.Version v = p.best();
        Catalog.FileRef f = v == null ? null : v.file();
        return f == null || f.name.isEmpty() ? p.id + ".bin" : safe(f.name);
    }

    /** `[[mods]]` entries of a `.hpack`: id, version (sha256 is checked by the index lookup). */
    private static List<String[]> modpackMods(String text) {
        List<String[]> out = new ArrayList<>();
        String id = null;
        String version = null;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("[[mods]]")) {
                if (id != null) out.add(new String[]{id, version == null ? "" : version});
                id = null;
                version = null;
                continue;
            }
            if (line.startsWith("#") || !line.contains("=")) continue;
            String key = line.substring(0, line.indexOf('=')).trim();
            String value = line.substring(line.indexOf('=') + 1).trim();
            value = value.replaceAll("^\"|\"$", "");
            if (key.equals("id")) id = value;
            if (key.equals("version")) version = value;
        }
        if (id != null) out.add(new String[]{id, version == null ? "" : version});
        return out;
    }

    // ---- helpers ----------------------------------------------------------

    private static void requireEntry(File zip, String name) throws Exception {
        try (ZipFile file = new ZipFile(zip)) {
            ZipEntry entry = file.getEntry(name);
            if (entry == null || entry.isDirectory()) {
                throw new IllegalStateException("not a pack: no " + name + " at its root");
            }
        }
    }

    private static String readEntry(File zip, String name) {
        try (ZipFile file = new ZipFile(zip)) {
            ZipEntry entry = file.getEntry(name);
            if (entry == null) return null;
            try (InputStream in = file.getInputStream(entry)) {
                return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static String lastLine(String text) {
        String[] lines = text.trim().split("\n");
        String last = lines[lines.length - 1].trim();
        return last.length() > 160 ? "\u2026" + last.substring(last.length() - 159) : last;
    }

    private static String safe(String name) {
        String clean = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) clean = "file";
        return clean.length() > 80 ? clean.substring(clean.length() - 80) : clean;
    }

    private static void copy(File from, File to) throws Exception {
        //noinspection ResultOfMethodCallIgnored
        to.getParentFile().mkdirs();
        try (InputStream in = new FileInputStream(from);
             OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

    private static void copyTree(File from, File to) throws Exception {
        if (from.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            to.mkdirs();
            File[] children = from.listFiles();
            if (children == null) return;
            for (File child : children) copyTree(child, new File(to, child.getName()));
            return;
        }
        copy(from, to);
    }

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    static String describe(Catalog.Project p) {
        return p.title.toLowerCase(Locale.ROOT);
    }
}
