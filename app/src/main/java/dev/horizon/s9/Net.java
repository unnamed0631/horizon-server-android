package dev.horizon.s9;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The three hosts the browser may talk to, and the one way it downloads anything: HTTPS only, a
 * size and a hash checked before the file is renamed into place. A tampered or truncated download
 * installs nothing.
 */
final class Net {
    private static final String AGENT =
            "horizon-android/0.11 (server manager; github.com/horizon-rust/horizon)";
    private static final long MAX_DOWNLOAD = 256L * 1024 * 1024;

    private Net() {}

    static String get(String url) throws Exception {
        HttpURLConnection c = open(url, 8000);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IllegalStateException("HTTP " + code + " from " + host(url));
            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buffer = new char[8192];
                int n;
                while ((n = r.read(buffer)) > 0) out.append(buffer, 0, n);
            }
            return out.toString();
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url, int readTimeoutMs) throws Exception {
        if (!url.startsWith("https://")) throw new IllegalStateException("not HTTPS: " + url);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(readTimeoutMs);
        c.setRequestProperty("User-Agent", AGENT);
        c.setRequestProperty("Accept", "application/json, text/plain, */*");
        c.setInstanceFollowRedirects(true);
        return c;
    }

    /**
     * Downloads `file.url` into `target`, checking its size and strongest hash. The bytes go to
     * `<target>.part` first, so an interrupted download never leaves a usable-looking file behind.
     */
    static void download(Catalog.FileRef file, File target, Consumer<Integer> progress)
            throws Exception {
        if (file.url == null || !file.url.startsWith("https://")) {
            throw new IllegalStateException("the file is not on HTTPS");
        }
        // Files come from the two sources' own servers; anything else is a redirect we refuse.
        String host = host(file.url);
        if (!host.equals("cdn.modrinth.com") && !host.equals("github.com")
                && !host.equals("objects.githubusercontent.com")) {
            throw new IllegalStateException("unexpected download host " + host);
        }
        if (file.size > MAX_DOWNLOAD) throw new IllegalStateException("the file is too large");
        File part = new File(target.getPath() + ".part");
        //noinspection ResultOfMethodCallIgnored
        target.getParentFile().mkdirs();
        MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        long total = 0;
        HttpURLConnection c = open(file.url, 30_000);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IllegalStateException("HTTP " + code + " from " + host(file.url));
            try (InputStream in = c.getInputStream();
                 OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[1 << 16];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                    sha512.update(buffer, 0, n);
                    sha256.update(buffer, 0, n);
                    total += n;
                    if (file.size > 0 && total > file.size) {
                        throw new IllegalStateException("the download is larger than promised");
                    }
                    if (progress != null && file.size > 0) {
                        progress.accept((int) Math.min(100, total * 100 / file.size));
                    }
                }
            }
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw e;
        } finally {
            c.disconnect();
        }
        if (file.size > 0 && total != file.size) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IllegalStateException("the download is " + total + " bytes, not " + file.size);
        }
        if (file.sha512 != null && !file.sha512.isEmpty()) {
            String got = hex(sha512.digest());
            if (!got.equalsIgnoreCase(file.sha512)) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new IllegalStateException("the file does not match its SHA-512");
            }
        } else if (file.sha256 != null && !file.sha256.isEmpty()) {
            String got = hex(sha256.digest());
            if (!got.equalsIgnoreCase(file.sha256)) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new IllegalStateException("the file does not match its SHA-256");
            }
        } else {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IllegalStateException("the source lists no checksum");
        }
        if (!part.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IllegalStateException("could not save " + target.getName());
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(Locale.US, "%02x", b));
        return out.toString();
    }

    static String host(String url) {
        try {
            return new URL(url).getHost();
        } catch (Exception e) {
            return url;
        }
    }

    private static String lanAddressCache;
    private static long lanAddressAt;

    static String lanAddress() {
        String host = lanAddressForPacks();
        return host == null ? "127.0.0.1" : host;
    }

    /** "lan", "vpn", or "none", for the badge on a server card. */
    static String networkKind() {
        if (lanAddressForPacks() != null) return "lan";
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase(Locale.ROOT);
                if (name.startsWith("tun") || name.startsWith("tap") || name.startsWith("wg")
                        || name.startsWith("ppp") || name.contains("vpn")) {
                    for (InetAddress address : Collections.list(ni.getInetAddresses())) {
                        if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                            return "vpn";
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall through to none.
        }
        return "none";
    }

    /**
     * The phone's address on the LAN, or null when it has none (no Wi-Fi, or only a VPN). Cached
     * for a few seconds: a phone that joins another network must not keep serving a dead URL.
     */
    static String lanAddressForPacks() {
        if (lanAddressCache != null && System.currentTimeMillis() - lanAddressAt < 30_000) {
            return lanAddressCache;
        }
        String best = null;
        int bestScore = -1;
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName().toLowerCase(Locale.ROOT);
                int interfaceScore = interfaceScore(name);
                for (InetAddress address : Collections.list(ni.getInetAddresses())) {
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) continue;
                    String host = address.getHostAddress();
                    int score = interfaceScore + privateScore(host);
                    if (score > bestScore) {
                        best = host;
                        bestScore = score;
                    }
                }
            }
        } catch (Exception ignored) {
            // No network: the address is only a hint anyway.
        }
        lanAddressCache = best;
        lanAddressAt = System.currentTimeMillis();
        return best;
    }

    /**
     * Prefer the Wi-Fi interface over a VPN or mobile connection. Android puts the VPN on tun/wg
     * and mobile data on rmnet/ccmni, so the first private address used to be the VPN's 10.x
     * address even when Wi-Fi had a usable 192.168 address. A VPN or mobile address is still a
     * fallback when it is the only network available.
     */
    private static int interfaceScore(String name) {
        if (name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap")
                || name.startsWith("eth")) return 40;
        if (name.startsWith("tun") || name.startsWith("tap") || name.startsWith("wg")
                || name.startsWith("ppp") || name.contains("vpn")) return 0;
        if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("clat")
                || name.startsWith("pdp") || name.startsWith("radio")) return 0;
        return 20;
    }

    private static int privateScore(String host) {
        if (host.startsWith("192.168.")) return 4;
        if (host.startsWith("172.")) {
            int dot = host.indexOf('.', 4);
            if (dot > 4) {
                try {
                    int second = Integer.parseInt(host.substring(4, dot));
                    if (second >= 16 && second <= 31) return 3;
                } catch (NumberFormatException ignored) {
                    // Not a private 172.16/12 address.
                }
            }
            return -1;
        }
        if (host.startsWith("10.")) return 1;
        return -1;
    }
}
