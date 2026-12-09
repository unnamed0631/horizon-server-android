package dev.horizon.s9;

import android.content.Context;
import android.os.StatFs;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * How much room this server takes: the shared game files, the world, backups, logs, everything
 * else in its folder, and what is left on the volume. Walking a world folder is cheap but not
 * free, so a snapshot is kept for a few seconds and used by every poll in between.
 */
final class Storage {
    static final class Snapshot {
        long game;
        long server;
        long world;
        long backups;
        long logs;
        long rest;
        long free;
        long volumeTotal;
    }

    private static final long TTL_MS = 10_000;
    private static final Map<String, Snapshot> CACHE = new HashMap<>();
    private static final Map<String, Long> AT = new HashMap<>();

    private Storage() {}

    /** A snapshot no older than ten seconds. Never call this on the UI thread. */
    static Snapshot snapshot(Context c, String slug) {
        synchronized (CACHE) {
            Long at = AT.get(slug);
            if (at != null && System.currentTimeMillis() - at < TTL_MS) return CACHE.get(slug);
        }
        Snapshot s = measure(c, slug);
        synchronized (CACHE) {
            CACHE.put(slug, s);
            AT.put(slug, System.currentTimeMillis());
        }
        return s;
    }

    /** Forget a server's numbers (after a backup, a delete, a file change). */
    static void invalidate(String slug) {
        synchronized (CACHE) {
            CACHE.remove(slug);
            AT.remove(slug);
        }
    }

    private static Snapshot measure(Context c, String slug) {
        Snapshot s = new Snapshot();
        File dir = Bin.serverDir(c, slug);
        s.game = size(Bin.gameDir(c));
        s.world = size(new File(dir, "world"));
        s.backups = size(new File(dir, "backups"));
        s.logs = size(new File(dir, "logs"));
        s.server = size(dir);
        s.rest = Math.max(0, s.server - s.world - s.backups - s.logs);
        try {
            StatFs stat = new StatFs(dir.getAbsolutePath());
            s.free = stat.getAvailableBytes();
            s.volumeTotal = stat.getTotalBytes();
        } catch (Exception ignored) {
            // The numbers are a report, not a control: a missing volume shows as "—".
        }
        return s;
    }

    /** Bytes under a folder, without following symlinks (servers link the shared resources). */
    static long size(File file) {
        if (file == null) return 0;
        try {
            if (java.nio.file.Files.isSymbolicLink(file.toPath())) return 0;
        } catch (Exception ignored) {
            // Fall through and try the plain read.
        }
        if (file.isFile()) return file.length();
        File[] children = file.listFiles();
        if (children == null) return 0;
        long total = 0;
        for (File child : children) total += size(child);
        return total;
    }
}
