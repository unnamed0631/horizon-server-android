package dev.horizon.s9;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The two static binaries, shipped as JNI libraries because Android only lets an app execute
 * files from its nativeLibraryDir (a payload in assets or filesDir cannot be exec'd on API 29+).
 */
final class Bin {
    private Bin() {}

    static File server(Context c) { return new File(nativeDir(c), "libhorizon-server.so"); }
    static File engine(Context c) { return new File(nativeDir(c), "libhorizon-engine.so"); }
    /** The launcher's port tool: a Java mod jar into folded Horizon content (`check`). */
    static File portPack(Context c) { return new File(nativeDir(c), "libhorizon-port.so"); }

    static String nativeDir(Context c) { return c.getApplicationInfo().nativeLibraryDir; }

    static File files(Context c) { return c.getFilesDir(); }

    /** All servers live here: `files/servers/<slug>/`. */
    static File servers(Context c) { return new File(c.getFilesDir(), "servers"); }

    static File serverDir(Context c, String slug) { return new File(servers(c), slug); }

    static File gameDir(Context c) { return new File(c.getFilesDir(), "game"); }

    static File resources(Context c) {
        return new File(gameDir(c), ".local/horizon-client/" + version());
    }

    static File engineData(Context c) { return new File(c.getFilesDir(), "engine-data.zip"); }

    static File logs(Context c) { return new File(c.getFilesDir(), "logs"); }

    static File logFile(Context c, String slug) { return new File(logs(c), slug + ".log"); }

    /** The pinned Minecraft version Horizon implements; the installer writes it under this name. */
    static String version() { return "26.3"; }

    /** A process for a binary, with the writable temp folder Android lacks. */
    static ProcessBuilder builder(Context c, File exe) {
        ProcessBuilder pb = new ProcessBuilder(exe.getAbsolutePath());
        pb.directory(c.getFilesDir());
        pb.environment().put("TMPDIR", c.getCacheDir().getAbsolutePath());
        pb.environment().put("HOME", c.getFilesDir().getAbsolutePath());
        return pb;
    }

    /** Copies one asset to a file, replacing it. */
    static void copyAsset(Context c, String name, File to) throws Exception {
        try (InputStream in = c.getAssets().open(name);
             OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

    /** Runs a command to the end, handing every output line to `line`; returns the exit code. */
    static int run(ProcessBuilder pb, Consumer<String> line) throws Exception {
        return run(pb, line, null);
    }

    /** The same, telling `started` which process to keep, so the caller can cancel it. */
    static int run(ProcessBuilder pb, Consumer<String> line, Consumer<Process> started)
            throws Exception {
        pb.redirectErrorStream(true);
        Process p = pb.start();
        if (started != null) started.accept(p);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (line != null) line.accept(l);
            }
        }
        return p.waitFor();
    }

    /** `horizon-server --dir <server> ...`: the app's way to run a one-shot command on one server. */
    static ProcessBuilder serverCommand(Context c, String slug, String... args) {
        ProcessBuilder pb = builder(c, server(c));
        pb.command().add("--dir");
        pb.command().add(serverDir(c, slug).getAbsolutePath());
        for (String arg : args) pb.command().add(arg);
        return pb;
    }

    /** `horizon-port-pack check <jar> <out>`: the same check the desktop browser runs. */
    static ProcessBuilder portCheck(Context c, File jar, File out) {
        ProcessBuilder pb = builder(c, portPack(c));
        pb.command().add("check");
        pb.command().add(jar.getAbsolutePath());
        pb.command().add(out.getAbsolutePath());
        return pb;
    }

    /** Console words split on spaces, keeping quoted runs together: `say "hello there"`. */
    static List<String> words(String line) {
        List<String> words = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
                continue;
            }
            if (!quoted && Character.isWhitespace(ch)) {
                if (current.length() > 0) {
                    words.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            current.append(ch);
        }
        if (current.length() > 0) words.add(current.toString());
        return words;
    }

    static void executable(File file) {
        //noinspection ResultOfMethodCallIgnored
        file.setExecutable(true, false);
        //noinspection ResultOfMethodCallIgnored
        file.setReadable(true, false);
    }
}
