package dev.horizon.s9;

import android.app.ActivityManager;
import android.content.Context;

/** The device's real memory, which the budget slider is built on. */
final class Memory {
    static final int MIN_MB = 512;
    static final int STEP_MB = 128;
    /** Below this much left for Android the config screen warns, and saving asks first. */
    static final int WARN_LEFT_MB = 500;

    private Memory() {}

    private static ActivityManager.MemoryInfo info(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try {
            am.getMemoryInfo(mi);
        } catch (Exception ignored) {
            // Keep the zeroes: the UI then says it could not read the memory.
        }
        return mi;
    }

    static long total(Context c) {
        return info(c).totalMem;
    }

    static long available(Context c) {
        ActivityManager.MemoryInfo mi = info(c);
        // availMem is what a new process could take; below it, memAvailable is the kernel's estimate.
        return Math.max(mi.availMem, 0);
    }

    /**
     * The largest budget the device can offer: all the memory a new process could take right now,
     * in 128 MB steps. The slider is allowed to reach it; the UI warns when too little would be
     * left for Android itself, rather than clamping the owner's choice away.
     */
    static int maxMb(Context c) {
        long bytes = available(c);
        int mb = (int) Math.max(MIN_MB, bytes / (1024 * 1024));
        mb = (mb / STEP_MB) * STEP_MB;
        return Math.max(MIN_MB, mb);
    }

    /** Bytes left for Android if the engine takes `mb` megabytes. Negative when over-committed. */
    static long leftover(Context c, int mb) {
        return available(c) - (long) mb * 1024 * 1024;
    }

    /** min(55% of the device, 2048 MB), clamped into the slider's range. */
    static int defaultMb(Context c) {
        int preferred = (int) Math.min(2048L, (long) (total(c) * 0.55 / (1024 * 1024)));
        preferred = Math.round((float) preferred / STEP_MB) * STEP_MB;
        return clampMb(c, preferred);
    }

    static int clampMb(Context c, int mb) {
        int stepped = Math.round((float) mb / STEP_MB) * STEP_MB;
        return Math.max(MIN_MB, Math.min(maxMb(c), stepped));
    }

    static String size(long bytes) {
        if (bytes <= 0) return "\u2014";
        if (bytes >= 1024L * 1024 * 1024) {
            return String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024));
        }
        return String.format("%.0f MB", bytes / (1024.0 * 1024));
    }

    static String mbLabel(int mb) {
        return mb >= 1024 ? String.format("%.1f GB", mb / 1024.0) : mb + " MB";
    }
}
