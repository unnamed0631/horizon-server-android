package dev.horizon.s9;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * The engine's own control endpoint (`.horizon/engine.json`, `--control-socket`): the last-resort
 * way to stop a game whose supervisor was killed. It is a JSON line per command over TCP.
 */
final class EngineControl {
    private EngineControl() {}

    private static final class Endpoint {
        final int port;
        final String token;

        Endpoint(int port, String token) {
            this.port = port;
            this.token = token;
        }
    }

    private static Endpoint endpoint(File serverDir) {
        String text = Toml.read(new File(serverDir, ".horizon/engine.json"));
        if (text.isEmpty()) return null;
        try {
            JSONObject json = new JSONObject(text);
            int port = json.optInt("port", 0);
            String token = json.optString("token", "");
            if (port <= 0 || token.isEmpty()) return null;
            return new Endpoint(port, token);
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether a live engine answers on its control socket. */
    static boolean alive(File serverDir) {
        return ask(serverDir, "server-status") != null;
    }

    /** Any engine for this folder, including one whose endpoint file was overwritten. */
    static boolean running(File serverDir) {
        return alive(serverDir) || hasStragglers(serverDir);
    }

    /**
     * This folder's engine and supervisor processes, found by their command lines. This is how a
     * 0.8-era orphan is found after its `engine.json` was overwritten; Android may hide other
     * processes from `/proc`, in which case this is simply empty and the endpoint path is all we
     * have.
     */
    private static int[] stragglers(File serverDir) {
        File[] entries = new File("/proc").listFiles();
        if (entries == null) return new int[0];
        String dir = serverDir.getAbsolutePath();
        String control = new File(serverDir, ".horizon/engine.json").getAbsolutePath();
        // `/data/data/...` and `/data/user/0/...` are the same folder through a symlink; an older
        // process may have the other spelling. Match the part after `servers/` too.
        String slug = serverDir.getName();
        String engineSuffix = "/servers/" + slug + "/.horizon/engine.json";
        String serverSuffix = "/servers/" + slug;
        int self = android.os.Process.myPid();
        java.util.ArrayList<Integer> pids = new java.util.ArrayList<>();
        for (File entry : entries) {
            int pid;
            try {
                pid = Integer.parseInt(entry.getName());
            } catch (NumberFormatException e) {
                continue;
            }
            if (pid == self) continue;
            try {
                byte[] raw = readCmdline(new File(entry, "cmdline"));
                if (raw == null || raw.length == 0) continue;
                String cmdline = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
                String[] args = cmdline.split("\u0000");
                if (args.length == 0) continue;
                boolean engine = isEngine(args[0])
                        && (cmdline.contains(control) || cmdline.contains(engineSuffix));
                boolean dirArg = false;
                for (String arg : args) {
                    if (arg.equals(dir) || arg.endsWith(serverSuffix)) {
                        dirArg = true;
                        break;
                    }
                }
                boolean supervisor = args[0].contains("horizon-server")
                        && java.util.Arrays.asList(args).contains("--dir")
                        && dirArg
                        && java.util.Arrays.asList(args).contains("run");
                if (engine || supervisor) pids.add(pid);
            } catch (Exception ignored) {
                // Not this app's process, or not readable: leave it alone.
            }
        }
        int[] out = new int[pids.size()];
        for (int i = 0; i < out.length; i++) out[i] = pids.get(i);
        return out;
    }

    /** `/proc/<pid>/cmdline` reports size 0, so `Files.readAllBytes` would return nothing. */
    private static byte[] readCmdline(File file) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[512];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isEngine(String program) {
        return program.contains("horizon-engine") || program.contains("horizon-client")
                || program.endsWith("libhorizon-engine.so") || program.endsWith("libhorizon-client.so");
    }

    static boolean hasStragglers(File serverDir) {
        return stragglers(serverDir).length > 0;
    }

    /** Stops engine or supervisor processes the control endpoint cannot reach (a 0.8-era orphan). */
    static boolean killStragglers(File serverDir) {
        int[] pids = stragglers(serverDir);
        boolean killed = false;
        for (int pid : pids) {
            try {
                android.os.Process.sendSignal(pid, 15);
                killed = true;
            } catch (Exception ignored) {
                // Another app's process, or already gone.
            }
        }
        if (!killed) return false;
        try {
            Thread.sleep(1500);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        for (int pid : pids) {
            if (!new File("/proc", String.valueOf(pid)).exists()) continue;
            try {
                android.os.Process.sendSignal(pid, 9);
            } catch (Exception ignored) {
                // Already gone.
            }
        }
        return true;
    }

    /** Asks an orphaned engine to stop, and waits for its socket to close. */
    static boolean stop(File serverDir) {
        JSONObject reply = ask(serverDir, "console stop");
        // The reply can be lost if the engine closes the socket while saving; the endpoint
        // disappearing is the real sign that it stopped.
        if (reply == null && !alive(serverDir)) return false;
        long deadline = System.currentTimeMillis() + 60_000;
        while (System.currentTimeMillis() < deadline) {
            if (!alive(serverDir)) return true;
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                return false;
            }
        }
        return false;
    }

    private static JSONObject ask(File serverDir, String line) {
        Endpoint endpoint = endpoint(serverDir);
        if (endpoint == null) return null;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(
                    InetAddress.getByName("127.0.0.1"), endpoint.port), 800);
            socket.setSoTimeout(2500);
            OutputStream out = socket.getOutputStream();
            out.write(("auth " + endpoint.token + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8));
            String auth = reader.readLine();
            if (auth == null) return null;
            JSONObject ok = new JSONObject(auth);
            if (!ok.optBoolean("ok", false)) return null;
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            String reply = reader.readLine();
            return reply == null ? null : new JSONObject(reply);
        } catch (Exception e) {
            return null;
        }
    }
}
