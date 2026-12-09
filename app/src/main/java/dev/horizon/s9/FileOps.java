package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** One server's files: list, read, rename, delete, and import, always inside the server folder. */
final class FileOps {
    static final int MAX_ROWS = 500;
    static final int MAX_VIEW_BYTES = 256 * 1024;

    private FileOps() {}

    static File root(Context c, String slug) {
        return Bin.serverDir(c, slug);
    }

    /** A path under the server folder, or null when it would escape it. */
    static File resolve(Context c, String slug, String relative) {
        try {
            File root = root(c, slug).getCanonicalFile();
            File candidate = relative == null || relative.isEmpty()
                    ? root : new File(root, relative).getCanonicalFile();
            String prefix = root.getPath() + File.separator;
            if (!candidate.getPath().equals(root.getPath())
                    && !candidate.getPath().startsWith(prefix)) return null;
            return candidate;
        } catch (Exception e) {
            return null;
        }
    }

    static String relative(Context c, String slug, File file) {
        try {
            String prefix = root(c, slug).getCanonicalPath() + File.separator;
            String full = file.getCanonicalPath();
            if (!full.startsWith(prefix)) return null;
            return full.substring(prefix.length());
        } catch (Exception e) {
            return null;
        }
    }

    static JSONObject list(Context c, String slug, String relative) throws Exception {
        JSONObject value = new JSONObject();
        File dir = resolve(c, slug, relative);
        if (dir == null || !dir.isDirectory()) {
            value.put("path", "");
            value.put("parent", "");
            value.put("entries", new JSONArray());
            value.put("problem", "That folder is not inside this server.");
            return value;
        }
        String path = relative(c, slug, dir);
        if (path == null) path = "";
        value.put("path", path);
        value.put("parent", parentOf(path));
        JSONArray entries = new JSONArray();
        File[] found = dir.listFiles();
        if (found == null) {
            value.put("entries", entries);
            value.put("problem", "The folder cannot be read.");
            return value;
        }
        java.util.Arrays.sort(found, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        int rows = 0;
        for (File file : found) {
            if (rows++ >= MAX_ROWS) break;
            JSONObject entry = new JSONObject();
            entry.put("name", file.getName());
            String child = relative(c, slug, file);
            entry.put("path", child == null ? file.getName() : child);
            entry.put("dir", file.isDirectory());
            entry.put("sizeBytes", file.length());
            entry.put("modified", file.lastModified());
            entries.put(entry);
        }
        value.put("entries", entries);
        value.put("problem", "");
        return value;
    }

    static JSONObject read(Context c, String slug, String relative) throws Exception {
        JSONObject value = new JSONObject();
        File file = resolve(c, slug, relative);
        if (file == null || !file.isFile()) {
            throw new IllegalArgumentException("That file is not inside this server.");
        }
        long length = file.length();
        boolean truncated = length > MAX_VIEW_BYTES;
        byte[] buffer = new byte[(int) Math.min(length, MAX_VIEW_BYTES)];
        try (InputStream in = new FileInputStream(file)) {
            int read = 0;
            while (read < buffer.length) {
                int n = in.read(buffer, read, buffer.length - read);
                if (n <= 0) break;
                read += n;
            }
        }
        value.put("text", new String(buffer, StandardCharsets.UTF_8));
        value.put("truncated", truncated);
        return value;
    }

    static void delete(Context c, String slug, String relative) throws Exception {
        File file = resolve(c, slug, relative);
        if (file == null || file.equals(root(c, slug))) {
            throw new IllegalArgumentException("That path is not inside this server.");
        }
        if (!deleteTree(file)) {
            throw new IllegalStateException("could not delete it (a folder must be empty)");
        }
        Storage.invalidate(slug);
        Log.add(slug, "-- deleted " + relative);
    }

    static void rename(Context c, String slug, String relative, String name) throws Exception {
        String next = name == null ? "" : name.trim();
        if (next.isEmpty() || next.contains("/") || next.contains("\\")
                || next.equals(".") || next.equals("..")) {
            throw new IllegalArgumentException("That is not a usable name.");
        }
        File file = resolve(c, slug, relative);
        if (file == null || file.equals(root(c, slug))) {
            throw new IllegalArgumentException("That path is not inside this server.");
        }
        File target = new File(file.getParentFile(), next);
        if (target.exists()) {
            throw new IllegalStateException("Something with that name already exists.");
        }
        if (!file.renameTo(target)) {
            throw new IllegalStateException("Could not rename it.");
        }
        Storage.invalidate(slug);
        Log.add(slug, "-- renamed " + relative + " to " + next);
    }

    static void importInto(Context c, String slug, String sourcePath, String dirPath) throws Exception {
        File source = new File(sourcePath);
        if (!source.isFile()) throw new IllegalArgumentException("The picked file is gone.");
        File dir = resolve(c, slug, dirPath);
        if (dir == null || !dir.isDirectory()) {
            throw new IllegalArgumentException("The folder is not inside this server.");
        }
        String name = source.getName().replace('/', '_').replace('\\', '_').trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "imported.bin";
        File target = unique(dir, name);
        dir.mkdirs();
        File temp = new File(dir, target.getName() + ".part");
        try (InputStream in = new FileInputStream(source);
             OutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            throw new IllegalStateException("could not write " + target.getName());
        }
        Storage.invalidate(slug);
        Log.add(slug, "-- imported " + target.getName());
    }

    private static boolean deleteTree(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null || children.length > 0) return false;
        }
        return file.delete();
    }

    static File unique(File dir, String name) {
        if (!new File(dir, name).exists()) return new File(dir, name);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 2; n < 1000; n++) {
            String candidate = base + " (" + n + ")" + ext;
            if (!new File(dir, candidate).exists()) return new File(dir, candidate);
        }
        return new File(dir, name);
    }

    static String parentOf(String path) {
        if (path == null || path.isEmpty()) return "";
        int slash = path.lastIndexOf('/');
        return slash <= 0 ? "" : path.substring(0, slash);
    }
}
