package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Backup files and the one command that makes, restores, or deletes one. */
final class Backups {
    private Backups() {}

    static File dir(Context c, String slug) {
        return new File(Bin.serverDir(c, slug), "backups");
    }

    static void create(Context c, String slug) throws Exception {
        run(c, slug, "backup");
    }

    static void restore(Context c, String slug, String name) throws Exception {
        if (!validName(name)) throw new IllegalArgumentException("bad backup name");
        run(c, slug, "restore", name, "--yes");
    }

    static void delete(Context c, String slug, String name) throws Exception {
        if (!validName(name)) throw new IllegalArgumentException("bad backup name");
        File file = new File(dir(c, slug), name);
        if (!file.isFile() || !file.delete()) {
            throw new IllegalStateException("could not delete " + name);
        }
        Log.add(slug, "-- deleted backup " + name);
    }

    static JSONArray list(Context c, String slug) {
        File dir = dir(c, slug);
        File[] found = dir.listFiles((d, name) -> name.endsWith(".zip"));
        JSONArray out = new JSONArray();
        if (found == null) return out;
        List<File> files = new ArrayList<>(Arrays.asList(found));
        files.sort(Comparator.comparing(File::getName).reversed());
        for (File file : files) {
            JSONObject entry = new JSONObject();
            try {
                entry.put("name", file.getName());
                entry.put("title", title(file));
                entry.put("kind", kind(file));
                entry.put("sizeBytes", file.length());
                entry.put("modified", file.lastModified());
            } catch (Exception ignored) {
                // A single unreadable entry must not hide the rest.
            }
            out.put(entry);
        }
        return out;
    }

    private static void run(Context c, String slug, String... args) throws Exception {
        File dir = Bin.serverDir(c, slug);
        if (Api.status(dir) == null && EngineControl.running(dir)) {
            throw new IllegalStateException("an engine is outliving its supervisor; stop it first");
        }
        String[] full = new String[args.length + 1];
        full[0] = "cmd";
        System.arraycopy(args, 0, full, 1, args.length);
        StringBuilder out = new StringBuilder();
        int code = Bin.run(Bin.serverCommand(c, slug, full),
                line -> out.append(line).append('\n'));
        String text = out.toString().trim();
        if (!text.isEmpty()) {
            for (String line : text.split("\n")) Log.add(slug, line);
        }
        if (code != 0) {
            throw new IllegalStateException(text.isEmpty() ? "command failed (" + code + ")" : text);
        }
    }

    private static boolean validName(String name) {
        return name != null && name.endsWith(".zip") && !name.contains("/") && !name.contains("\\")
                && !name.equals("..") && !name.startsWith(".");
    }

    static String title(File backup) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                .format(new Date(backup.lastModified()));
    }

    static String kind(File backup) {
        String name = base(backup);
        if (name.length() > 20 && name.charAt(19) == '-') return name.substring(20) + " backup";
        return "backup";
    }

    private static String base(File backup) {
        String name = backup.getName();
        return name.endsWith(".zip") ? name.substring(0, name.length() - 4) : name;
    }
}
