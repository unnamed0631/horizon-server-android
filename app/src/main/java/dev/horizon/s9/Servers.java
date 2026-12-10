package dev.horizon.s9;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The servers on this phone: {@code files/servers/<slug>/}, one folder each. */
final class Servers {
    static final String DEFAULT = "default";
    static final int FIRST_PORT = 25565;
    static final int FIRST_PANEL_PORT = 8130;

    private Servers() {}

    /** `files/server/` (the one-server app) becomes `files/servers/default/`, world and all. */
    static void migrate(Context c) {
        File root = Bin.servers(c);
        //noinspection ResultOfMethodCallIgnored
        root.mkdirs();
        File legacy = new File(c.getFilesDir(), "server");
        File target = new File(root, DEFAULT);
        if (legacy.isDirectory() && !target.exists()) {
            boolean moved = legacy.renameTo(target);
            if (!moved) {
                try {
                    copyTree(legacy, target);
                    moved = true;
                } catch (Exception e) {
                    Log.add(DEFAULT, "!! could not move files/server to files/servers/default: " + e);
                }
            }
            if (moved) {
                Log.add(DEFAULT, "-- moved the old server folder to files/servers/" + DEFAULT);
            }
        } else if (legacy.isDirectory() && target.exists()) {
            Log.add(DEFAULT, "!! files/server and files/servers/default both exist; using the latter");
        }
        for (String slug : slugs(c)) migrateLegacyServer(c, slug);
    }

    /**
     * A folder written by the previous engine points at its own binary, keeps its memory in
     * `.horizon-ui.toml`, and has no `idle_stop_minutes`. Rewrite only those values so the Horizon
     * supervisor can start it; the world, mods and every other key are left untouched. Leaves
     * `.horizon-ui.toml` in place: reinstalling the old APK still finds its settings.
     */
    private static void migrateLegacyServer(Context c, String slug) {
        File dir = Bin.serverDir(c, slug);
        File toml = new File(dir, "server.toml");
        String text = Toml.read(toml);
        if (text.isEmpty()) return;
        File ui = new File(dir, ".horizon-ui.toml");
        // The engine filename is the durable marker: the old build always wrote its own binary
        // there, and after this rewrite the name is Horizon's, so a second start does not migrate
        // again. Do not match the package name: it also contains "horizon".
        String enginePath = Toml.get(text, "engine", "path").toLowerCase(Locale.ROOT);
        boolean horizonEngine = enginePath.endsWith("libhorizon-engine.so");
        boolean legacy = ui.isFile() && !enginePath.isEmpty() && !horizonEngine;
        if (!legacy) return;
        try {
            String uiText = Toml.read(ui);
            int memory = Toml.getInt(uiText, "ui", "memory_mb", 0);
            if (memory <= 0) {
                memory = Toml.getInt(text, "engine", "memory_limit_mb", Memory.defaultMb(c));
            }
            memory = Memory.clampMb(c, memory);
            int idle = Toml.getInt(uiText, "ui", "idle_minutes", -1);
            if (idle < 0) idle = Toml.getInt(text, "server", "idle_stop_minutes", 0);
            idle = Math.max(0, Math.min(idle, 10080));
            text = Toml.set(text, "engine", "path",
                    Toml.quote(Bin.engine(c).getAbsolutePath()));
            text = Toml.set(text, "engine", "resources",
                    Toml.quote(Bin.resources(c).getAbsolutePath()));
            text = Toml.set(text, "engine", "memory_limit_mb", String.valueOf(memory));
            text = Toml.set(text, "server", "idle_stop_minutes", String.valueOf(idle));
            Toml.write(toml, text);
            Log.add(slug, "-- migrated the server settings to the Horizon engine");
        } catch (Exception e) {
            Log.add(slug, "!! could not migrate the old server settings: " + e);
        }
    }

    static List<String> slugs(Context c) {
        File root = Bin.servers(c);
        File[] dirs = root.listFiles(File::isDirectory);
        List<String> slugs = new ArrayList<>();
        if (dirs == null) return slugs;
        Arrays.sort(dirs, Comparator.comparing(File::getName));
        // The default server first; the rest by their display name.
        outer:
        for (File dir : dirs) {
            String name = dir.getName();
            if (name.startsWith(".")) continue;
            if (name.equals(DEFAULT)) {
                slugs.add(0, name);
                continue;
            }
            for (int i = 0; i < slugs.size(); i++) {
                if (slugs.get(i).equals(DEFAULT)) {
                    slugs.add(i + 1, name);
                    continue outer;
                }
            }
            slugs.add(name);
        }
        return slugs;
    }

    static boolean exists(Context c, String slug) {
        return slug != null && new File(Bin.servers(c), slug).isDirectory();
    }

    static String displayName(Context c, String slug) {
        File name = new File(Bin.serverDir(c, slug), ".horizon/name");
        String stored = Toml.read(name).trim();
        if (!stored.isEmpty()) return stored;
        return prettify(slug);
    }

    static void setDisplayName(Context c, String slug, String name) throws Exception {
        File dir = new File(Bin.serverDir(c, slug), ".horizon");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        Toml.write(new File(dir, "name"), name.trim() + "\n");
    }

    static String prettify(String slug) {
        String[] words = slug.replace('_', '-').split("-");
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.length() == 0 ? slug : out.toString();
    }

    static String slugify(String name) {
        String ascii = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKD)
                .replaceAll("[^A-Za-z0-9 _-]", "").toLowerCase(Locale.ROOT).trim();
        String slug = ascii.replaceAll("[_ ]+", "-").replaceAll("-+", "-").replaceAll("^-|-$", "");
        if (slug.length() > 32) slug = slug.substring(0, 32).replaceAll("-$", "");
        return slug.isEmpty() ? "server" : slug;
    }

    static String unique(Context c, String base) {
        String slug = slugify(base);
        String candidate = slug;
        int n = 2;
        while (exists(c, candidate)) candidate = slug + "-" + n++;
        return candidate;
    }

    static int serverPort(Context c, String slug) {
        String toml = Toml.read(new File(Bin.serverDir(c, slug), "server.toml"));
        return Toml.getInt(toml, "server", "port", FIRST_PORT);
    }

    static int panelPort(Context c, String slug) {
        String toml = Toml.read(new File(Bin.serverDir(c, slug), "server.toml"));
        return Api.port(Toml.get(toml, "panel", "bind"));
    }

    static int suggestedPort(Context c) {
        int port = FIRST_PORT;
        for (String slug : slugs(c)) port = Math.max(port, serverPort(c, slug) + 1);
        while (port <= 65535 && (portUsed(c, port, null) || !free(port))) port++;
        return Math.min(65535, port);
    }

    static int suggestedPanelPort(Context c) {
        int port = FIRST_PANEL_PORT;
        for (String slug : slugs(c)) port = Math.max(port, panelPort(c, slug) + 1);
        while (port <= 65535 && (panelUsed(c, port, null) || !free(port))) port++;
        return Math.min(65535, port);
    }

    /** Whether nothing on this phone holds the port right now: a hint, not a reservation. */
    static boolean free(int port) {
        if (port < 1 || port > 65535) return false;
        try (java.net.ServerSocket socket = new java.net.ServerSocket()) {
            socket.setReuseAddress(true);
            socket.bind(new java.net.InetSocketAddress(
                    java.net.InetAddress.getByName("127.0.0.1"), port));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean portUsed(Context c, int port, String exceptSlug) {
        for (String slug : slugs(c)) {
            if (slug.equals(exceptSlug)) continue;
            if (serverPort(c, slug) == port) return true;
        }
        return false;
    }

    static boolean panelUsed(Context c, int port, String exceptSlug) {
        for (String slug : slugs(c)) {
            if (slug.equals(exceptSlug)) continue;
            if (panelPort(c, slug) == port) return true;
        }
        return false;
    }

    /** The folder for a new server; the caller initialises it. */
    static File createDir(Context c, String slug) throws Exception {
        File dir = Bin.serverDir(c, slug);
        if (!dir.mkdirs() && !dir.isDirectory()) {
            throw new IllegalStateException("could not create " + dir);
        }
        linkResources(c, dir);
        return dir;
    }

    /** Every server shares the one prepared resource folder, through a symlink. */
    static void linkResources(Context c, File dir) {
        File link = new File(dir, "resources");
        File target = Bin.resources(c);
        if (!target.isDirectory()) return;
        java.nio.file.Path linkPath = link.toPath();
        java.nio.file.Path targetPath = target.toPath();
        if (java.nio.file.Files.exists(linkPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            // A real folder is the owner's data: never replace it. A symlink left by another
            // engine build, with a different resources path, is ours to repair.
            if (!java.nio.file.Files.isSymbolicLink(linkPath)) return;
            try {
                if (java.nio.file.Files.readSymbolicLink(linkPath).equals(targetPath)) return;
                java.nio.file.Files.delete(linkPath);
            } catch (Exception e) {
                Log.add(dir.getName(), "!! could not replace the game resources link: " + e);
                return;
            }
        }
        try {
            java.nio.file.Files.createSymbolicLink(linkPath, targetPath);
        } catch (Exception e) {
            Log.add(dir.getName(), "!! could not link the game resources: " + e);
        }
    }

    static void delete(Context c, String slug) {
        File dir = Bin.serverDir(c, slug);
        deleteTree(dir);
        Log.remove(c, slug);
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    static void copyTree(File from, File to) throws Exception {
        if (from.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            to.mkdirs();
            File[] children = from.listFiles();
            if (children == null) return;
            for (File child : children) copyTree(child, new File(to, child.getName()));
            return;
        }
        try (InputStream in = new FileInputStream(from);
             OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

}
