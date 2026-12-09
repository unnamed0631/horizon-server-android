package dev.horizon.s9;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Serves the server's resource pack on the LAN, because a player's client must download it over
 * HTTP and the phone is where it lives. Only one route exists: GET /pack/&lt;slug&gt;/pack.zip, and
 * only for a file inside that server's resourcepacks folder. Nothing else is reachable: the panel
 * and its token are not on this listener.
 */
final class PackServer {
    private static final int FIRST_PORT = 8137;
    private static final int LAST_PORT = 8147;
    private static final String PREFS = "horizon";

    private static ServerSocket socket;
    private static Thread thread;
    private static int port = FIRST_PORT;
    private static volatile boolean running;

    private PackServer() {}

    static int port() {
        return port;
    }

    /** Starts the listener once, on a port that stays the same across restarts when it can. */
    static synchronized void ensure(Context c) {
        if (running) return;
        android.content.SharedPreferences prefs =
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int wanted = prefs.getInt("pack_port", FIRST_PORT);
        for (int i = 0; i < LAST_PORT - FIRST_PORT + 1; i++) {
            int candidate = FIRST_PORT + ((wanted - FIRST_PORT + i) % (LAST_PORT - FIRST_PORT + 1));
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(candidate));
                socket = s;
                port = candidate;
                if (candidate != wanted) prefs.edit().putInt("pack_port", candidate).apply();
                running = true;
                thread = new Thread(() -> accept(c), "pack-server");
                thread.setDaemon(true);
                thread.start();
                return;
            } catch (Exception ignored) {
                // Try the next port: another app (or an older copy of this one) holds it.
            }
        }
    }

    static synchronized void stop() {
        running = false;
        if (socket != null) {
            try {
                socket.close();
            } catch (Exception ignored) {
                // Already closed.
            }
            socket = null;
        }
    }

    private static void accept(Context c) {
        while (running) {
            Socket client = null;
            try {
                client = socket.accept();
                handle(c, client);
            } catch (Exception ignored) {
                if (!running) return;
            } finally {
                if (client != null) {
                    try {
                        client.close();
                    } catch (Exception ignored) {
                        // The response is already written.
                    }
                }
            }
        }
    }

    private static void handle(Context c, Socket client) {
        try {
            client.setSoTimeout(10_000);
            InputStream in = client.getInputStream();
            StringBuilder head = new StringBuilder();
            int ch;
            while ((ch = in.read()) >= 0) {
                head.append((char) ch);
                if (head.length() >= 4 && head.substring(head.length() - 4).equals("\r\n\r\n")) break;
                if (head.length() > 8192) return; // Not a request we serve.
            }
            String[] lines = head.toString().split("\r\n");
            if (lines.length == 0) return;
            String[] request = lines[0].split(" ");
            if (request.length < 2) return;
            String method = request[0];
            String path = request[1];
            if (!"GET".equals(method) && !"HEAD".equals(method)) {
                respond(client, 405, "Method Not Allowed", null, 0, method);
                return;
            }
            // /pack/<slug>/pack.zip -> ["", "pack", "<slug>", "pack.zip"]
            String[] parts = path.split("/");
            if (parts.length != 4 || !"pack".equals(parts[1])
                    || !Packs.NAME.equals(parts[3])) {
                respond(client, 404, "Not Found", null, 0, method);
                return;
            }
            String slug = parts[2];
            if (!safeSlug(slug)) {
                respond(client, 404, "Not Found", null, 0, method);
                return;
            }
            File pack = Packs.file(c, slug);
            if (!pack.isFile()) {
                respond(client, 404, "Not Found", null, 0, method);
                return;
            }
            long length = pack.length();
            OutputStream out = client.getOutputStream();
            String header = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: application/zip\r\n"
                    + "Content-Length: " + length + "\r\n"
                    + "Cache-Control: no-cache\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            if ("GET".equals(method)) {
                try (InputStream file = new FileInputStream(pack)) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = file.read(buffer)) > 0; ) out.write(buffer, 0, n);
                }
            }
            out.flush();
        } catch (Exception ignored) {
            // A player who gave up is not an error worth a line in the console.
        }
    }

    /** A slug is the folder name: no separators, no dots-only names. */
    private static boolean safeSlug(String slug) {
        if (slug.isEmpty() || slug.equals(".") || slug.equals("..")) return false;
        for (int i = 0; i < slug.length(); i++) {
            char ch = slug.charAt(i);
            if (!(Character.isLetterOrDigit(ch) || ch == '-' || ch == '_')) return false;
        }
        return true;
    }

    private static void respond(Socket client, int code, String reason, byte[] body, long length,
                                String method) {
        try {
            OutputStream out = client.getOutputStream();
            String header = String.format(Locale.US,
                    "HTTP/1.1 %d %s\r\nContent-Type: text/plain; charset=utf-8\r\n"
                            + "Content-Length: %d\r\nConnection: close\r\n\r\n",
                    code, reason, length);
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            if (!"HEAD".equals(method) && body != null) out.write(body);
            out.flush();
        } catch (Exception ignored) {
            // The client is gone.
        }
    }
}
