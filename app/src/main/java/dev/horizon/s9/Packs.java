package dev.horizon.s9;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * The server's resource pack ("texture pack"): one zip in {@code <server>/resourcepacks/pack.zip},
 * served over the LAN by {@link PackServer} and written into {@code [properties]} as vanilla's
 * {@code resource-pack} keys, which the engine already pushes to every player who joins. A pack can
 * also be a URL the owner hosts somewhere else; then nothing is served from the phone.
 */
final class Packs {
    static final String DIR = "resourcepacks";
    static final String NAME = "pack.zip";

    private Packs() {}

    static File dir(Context c, String slug) {
        return new File(Bin.serverDir(c, slug), DIR);
    }

    static File file(Context c, String slug) {
        return new File(dir(c, slug), NAME);
    }


    /** Copies a picked zip into the server's resourcepacks folder. */
    static void importFile(Context c, String slug, String sourcePath) throws Exception {
        java.io.File source = new java.io.File(sourcePath);
        if (!source.isFile()) throw new IllegalArgumentException("The picked file is gone.");
        java.io.File dir = dir(c, slug);
        dir.mkdirs();
        java.io.File target = file(c, slug);
        java.io.File temp = new java.io.File(dir, NAME + ".part");
        try (java.io.InputStream in = new java.io.FileInputStream(source);
             java.io.OutputStream out = new java.io.FileOutputStream(temp)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            throw new IllegalStateException("could not write the pack");
        }
        Storage.invalidate(slug);
        Log.add(slug, "-- texture pack copied");
    }

    /** Removes the local pack and the keys that pointed players at it. */
    static void clear(Context c, String slug) throws Exception {
        java.io.File target = file(c, slug);
        if (target.isFile() && !target.delete()) {
            throw new IllegalStateException("could not delete the pack");
        }
        java.io.File toml = new java.io.File(Bin.serverDir(c, slug), "server.toml");
        String text = Toml.read(toml);
        if (!text.isEmpty()) {
            Toml.write(toml, write(c, slug, text, false, "", false));
        }
        Storage.invalidate(slug);
        Log.add(slug, "-- texture pack removed");
    }

    static boolean local(Context c, String slug) {
        return file(c, slug).isFile();
    }

    /** The URL a player can fetch this pack from, or null when the phone has no LAN address. */
    static String url(String slug) {
        String host = Net.lanAddressForPacks();
        if (host == null || host.startsWith("127.")) return null;
        return "http://" + host + ":" + PackServer.port() + "/pack/" + slug + "/" + NAME;
    }

    /**
     * Writes the pack choice into server.toml's `[properties]` section: a local zip (served by the
     * app, with its SHA-1) or a URL the owner hosts. No choice removes the keys again.
     */
    static String write(Context c, String slug, String toml, boolean keepFile, String remoteUrl,
                        boolean required) {
        String text = toml;
        if (keepFile && file(c, slug).isFile()) {
            String url = url(slug);
            if (url == null) {
                // No LAN address (no Wi-Fi, or a VPN): a dead URL is worse than an honest absence.
                return remove(text);
            }
            text = Toml.set(text, "properties", "resource-pack", Toml.quote(url));
            text = Toml.set(text, "properties", "resource-pack-sha1", Toml.quote(sha1(file(c, slug))));
        } else if (remoteUrl != null && !remoteUrl.trim().isEmpty()) {
            text = Toml.set(text, "properties", "resource-pack", Toml.quote(remoteUrl.trim()));
            // A SHA-1 from a previous local pack would not match this one; no hash is honest.
            text = Toml.remove(text, "properties", "resource-pack-sha1");
        } else {
            return remove(text);
        }
        text = Toml.set(text, "properties", "require-resource-pack", String.valueOf(required));
        return text;
    }

    private static String remove(String text) {
        text = Toml.remove(text, "properties", "resource-pack");
        text = Toml.remove(text, "properties", "resource-pack-sha1");
        text = Toml.remove(text, "properties", "require-resource-pack");
        return text;
    }

    /** Called before every start: a local pack's URL follows the phone's current LAN address. */
    static void refresh(Context c, String slug) {
        File pack = file(c, slug);
        if (!pack.isFile()) return;
        File tomlFile = new File(Bin.serverDir(c, slug), "server.toml");
        String text = Toml.read(tomlFile);
        if (text.isEmpty()) return;
        String url = url(slug);
        if (url == null) return;
        try {
            text = Toml.set(text, "properties", "resource-pack", Toml.quote(url));
            text = Toml.set(text, "properties", "resource-pack-sha1", Toml.quote(sha1(pack)));
            Toml.write(tomlFile, text);
        } catch (Exception e) {
            Log.add(slug, "!! could not refresh the resource pack URL: " + e);
        }
    }

    /** SHA-1 hex of the pack, the form vanilla's resource-pack-sha1 takes. */
    static String sha1(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
            return hex(digest.digest());
        } catch (Exception e) {
            return "";
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(Locale.US, "%02x", b));
        return out.toString();
    }
}
