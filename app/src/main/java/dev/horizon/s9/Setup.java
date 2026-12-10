package dev.horizon.s9;

import android.content.Context;

import java.io.File;
import java.net.InetAddress;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * First run and server creation: the one prepared Minecraft folder (shared by every server), the
 * per-server folder, and the settings the app owns (`no_login`, the panel port, the memory budget).
 */
final class Setup {
    /** The installer that produced files/game; kept at v2 so an upgrade doesn't download 150 MB again. */
    static final String MARKER = "installed-v2.ok";
    private static final Pattern PROGRESS_PATTERN = Pattern.compile("\\b(\\d{1,3})%");
    private static final String[] HOSTS = {
            "piston-meta.mojang.com", "piston-data.mojang.com",
            "resources.download.minecraft.net",
    };

    private static volatile boolean installing;
    private static volatile boolean cancelRequested;
    private static volatile Process process;
    private static volatile String statusLine = "";
    private static volatile String error = "";
    private static volatile int progress = -1;
    private static final Set<String> INITIALISING = ConcurrentHashMap.newKeySet();
    static volatile Runnable onChange;

    private Setup() {}

    static boolean installing() {
        return installing;
    }

    static String statusLine() {
        return statusLine;
    }

    static String error() {
        return error;
    }

    static int progress() {
        return progress;
    }

    static boolean initialising(String slug) {
        return INITIALISING.contains(slug);
    }

    static boolean installed(Context c) {
        return Versions.installed(c, Versions.selectedId(c));
    }

    /** True while a download runs, so the UI shows progress instead of offering it again. */
    static boolean downloading() {
        return installing;
    }

    private static void changed() {
        Runnable listener = onChange;
        if (listener != null) listener.run();
    }

    /**
     * Makes the app ready without touching the network: if the game files are installed, repair or
     * create the server folders. When they aren't, the list offers "Download game files" and this
     * does nothing — no first-run download happens behind the owner's back.
     */
    static synchronized void ensure(Context c) {
        Servers.migrate(c);
        if (!installed(c)) {
            statusLine = "";
            changed();
            return;
        }
        try {
            statusLine = "";
            error = "";
            if (Servers.slugs(c).isEmpty()) {
                createServer(c, Servers.DEFAULT, "My server", Servers.FIRST_PORT,
                        Servers.FIRST_PANEL_PORT, "world", Memory.defaultMb(c));
            }
            for (String slug : Servers.slugs(c)) {
                ensureServer(c, slug);
                // A folder left by a failed creation (or a half-copied migration) has no settings yet.
                if (!new File(Bin.serverDir(c, slug), "server.toml").isFile()) {
                    Log.add(slug, "-- repairing: server.toml is missing");
                    createServer(c, slug, Servers.displayName(c, slug), Servers.suggestedPort(c),
                            Servers.suggestedPanelPort(c), "world", Memory.defaultMb(c));
                }
            }
        } catch (Exception e) {
            error = String.valueOf(e.getMessage() == null ? e : e.getMessage());
            Log.add(Servers.DEFAULT, "!! setup failed: " + e);
            changed();
        }
    }

    /** The Download button: fetch the selected version, then finish setup. Idempotent. */
    static void downloadNow(Context c) {
        new Thread(() -> downloadAndFinish(c), "setup-download").start();
    }

    private static synchronized void downloadAndFinish(Context c) {
        if (installing) return;
        try {
            install(c);
        } catch (Exception e) {
            installing = false;
            statusLine = "";
            String why = String.valueOf(e.getMessage() == null ? e : e.getMessage());
            // A cancel is a decision, not a failure: no red card for it.
            error = "cancelled".equals(why) ? "" : why;
            if (!"cancelled".equals(why)) Log.add(Servers.DEFAULT, "!! download failed: " + e);
            changed();
            return;
        }
        ensure(c);
        changed();
    }

    /** Stops the installer; what it had half-written is checked again on the next attempt. */
    static void cancel() {
        cancelRequested = true;
        Process running = process;
        if (running != null) running.destroy();
    }

    /** Unpacks the tables Java used to generate, then downloads the selected version from Mojang. */
    private static void install(Context c) throws Exception {
        installing = true;
        cancelRequested = false;
        error = "";
        progress = -1;
        Versions.Entry version = Versions.selected(c);
        statusLine = "Preparing Minecraft " + version.id + " (about "
                + Memory.size(version.downloadBytes) + ")";
        changed();
        try {
            download(c, version);
        } finally {
            installing = false;
            process = null;
            statusLine = "";
            progress = -1;
            changed();
        }
    }

    private static void download(Context c, Versions.Entry version) throws Exception {
        Log.add(Servers.DEFAULT, "-- first run: installing Minecraft " + version.id + " from Mojang");
        Bin.copyAsset(c, "engine-data.zip", Bin.engineData(c));
        Bin.executable(Bin.engine(c));
        ProcessBuilder install = Bin.builder(c, Bin.engine(c));
        install.command().add("--install-resources");
        install.command().add(Bin.gameDir(c).getAbsolutePath());
        install.command().add("--engine-data");
        install.command().add(Bin.engineData(c).getAbsolutePath());
        for (String host : HOSTS) {
            try {
                InetAddress address = InetAddress.getAllByName(host)[0];
                install.command().add("--resolve");
                install.command().add(host + "=" + address.getHostAddress());
            } catch (Exception e) {
                Log.add(Servers.DEFAULT, "cannot resolve " + host + ": " + e);
            }
        }
        int code = Bin.run(install, line -> {
            // The server installer only passes --install-resources (no --sounds), but its
            // progress line still says "resources and sound". Do not repeat that here.
            String shown = line.replace(
                    "Downloading game resources and sound", "Downloading game resources");
            statusLine = lastLine(shown);
            Matcher matcher = PROGRESS_PATTERN.matcher(shown);
            if (matcher.find()) {
                try {
                    int pct = Integer.parseInt(matcher.group(1));
                    progress = Math.max(0, Math.min(100, pct));
                } catch (NumberFormatException ignored) {
                }
            }
            Log.add(Servers.DEFAULT, shown);
        }, p -> process = p);
        if (cancelRequested) throw new IllegalStateException("cancelled");
        if (code != 0 || !new File(Bin.resources(c), "horizon-resources.json").isFile()) {
            // The installer's own last line is the useful one ("no network", a Mojang error...).
            throw new IllegalStateException(statusLine.isEmpty()
                    ? "the installer stopped (" + code + ")" : statusLine);
        }
        //noinspection ResultOfMethodCallIgnored
        Versions.marker(c, version.id).createNewFile();
        if ("26.3".equals(version.id)) {
            //noinspection ResultOfMethodCallIgnored
            new File(Bin.files(c), MARKER).createNewFile();
        }
        Log.add(Servers.DEFAULT, "-- Minecraft " + version.id + " is installed");
    }

    /** Creates a new server folder, initialises it with `horizon-server init`, and applies the app's settings. */
    static void createServer(Context c, String name, int port, int panelPort, String world,
                             int memoryMb) throws Exception {
        createServer(c, null, name, port, panelPort, world, memoryMb);
    }

    /** `slug` null picks one from `name`; a default server asks for `default` explicitly. */
    static void createServer(Context c, String slug, String name, int port, int panelPort,
                             String world, int memoryMb) throws Exception {
        if (slug == null) slug = Servers.unique(c, name);
        INITIALISING.add(slug);
        Servers.setDisplayName(c, slug, name);
        changed();
        File dir = Servers.createDir(c, slug);
        try {
            Log.add(slug, "-- creating " + name + " (port " + port + ", world " + world + ")");
            ProcessBuilder init = Bin.builder(c, Bin.server(c));
            init.command().add("--dir");
            init.command().add(dir.getAbsolutePath());
            init.command().add("init");
            init.command().add("--eula");
            init.command().add("--yes");
            init.command().add("--world");
            init.command().add(world);
            init.command().add("--port");
            init.command().add(String.valueOf(port));
            init.command().add("--offline");
            init.command().add("--no-whitelist");
            final String finalSlug = slug;
            int code = Bin.run(init, line -> Log.add(finalSlug, line));
            if (code != 0) throw new IllegalStateException("horizon-server init stopped (" + code + ")");
            Bin.executable(Bin.server(c));
            Bin.executable(Bin.engine(c));
            apply(c, slug, panelPort, memoryMb);
            Servers.linkResources(c, dir);
            Log.add(slug, "-- server ready");
        } catch (Exception e) {
            // Nothing usable was written: leave no half server behind. A folder that got as far as
            // server.toml stays, so the repair in ensure() can finish it.
            if (!new File(dir, "server.toml").isFile()) Servers.delete(c, slug);
            throw e;
        } finally {
            INITIALISING.remove(slug);
            changed();
        }
    }

    /** The settings the app owns, written once after `init` and again by the config screen. */
    static void apply(Context c, String slug, int panelPort, int memoryMb) throws Exception {
        File toml = new File(Bin.serverDir(c, slug), "server.toml");
        String text = Toml.read(toml);
        if (text.isEmpty()) throw new IllegalStateException("server.toml was not written");
        text = Toml.set(text, "panel", "bind", Toml.quote("127.0.0.1:" + panelPort));
        // The app no longer embeds the panel, so it needs no login bypass. A user who opens the
        // panel from a browser can still mint a link with `horizon-server panel`.
        text = Toml.set(text, "panel", "no_login", "false");
        text = Toml.set(text, "panel", "allow_public", "false");
        text = Toml.set(text, "engine", "memory_limit_mb", String.valueOf(memoryMb));
        Toml.write(toml, text);
    }

    /** Idempotent per-server fixes: the resources link and the app's `no_login`. */
    static void ensureServer(Context c, String slug) {
        File dir = Bin.serverDir(c, slug);
        if (!dir.isDirectory()) return;
        Servers.linkResources(c, dir);
        File toml = new File(dir, "server.toml");
        String text = Toml.read(toml);
        if (text.isEmpty()) return;
        try {
            String bind = Toml.get(text, "panel", "bind");
            if (bind.isEmpty()) {
                bind = "127.0.0.1:" + Servers.suggestedPanelPort(c);
                text = Toml.set(text, "panel", "bind", Toml.quote(bind));
            }
            // Older versions left `no_login = true` for the app's WebView. Don't flip a setting the
            // owner may use from a browser; only make sure a new file has it off.
            if (!text.contains("no_login")) text = Toml.set(text, "panel", "no_login", "false");
            boolean loopback = bind.startsWith("127.0.0.1:") || bind.startsWith("localhost:")
                    || bind.startsWith("[::1]:");
            if (!loopback) text = Toml.set(text, "panel", "allow_public", "false");
            if (!text.contains("idle_stop_minutes")) {
                text = Toml.set(text, "server", "idle_stop_minutes", "0");
            }
            if (!text.contains("memory_limit_mb")) {
                text = Toml.set(text, "engine", "memory_limit_mb",
                        String.valueOf(Memory.defaultMb(c)));
            }
            Toml.write(toml, text);
        } catch (Exception e) {
            Log.add(slug, "!! could not prepare server.toml: " + e);
        }
    }

    /** Tries the download again after a failure. */
    static void retry(Context c) {
        error = "";
        changed();
        downloadNow(c);
    }

    private static String lastLine(String line) {
        String text = line.trim();
        if (text.length() > 120) text = "\u2026" + text.substring(text.length() - 119);
        return text;
    }

    static Set<String> initialisingSlugs() {
        return Collections.unmodifiableSet(INITIALISING);
    }
}
