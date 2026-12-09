package dev.horizon.s9;

import android.content.Context;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** `horizon-mods.txt` beside the server's options: `mod.<id>:true|false`, the engine's own format. */
final class ModList {
    private ModList() {}

    static File file(Context c, String slug) {
        return new File(Bin.serverDir(c, slug), "horizon-mods.txt");
    }

    static boolean enabled(File file, String id) {
        String text = Toml.read(file);
        for (String line : text.split("\n")) {
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            if (line.substring(0, colon).trim().equals("mod." + id)) {
                return "true".equals(line.substring(colon + 1).trim());
            }
        }
        return false;
    }

    /** Adds or replaces the mod's line, keeping every other key (`key.<id>.<name>` too). */
    static boolean setEnabled(File file, String id, boolean on) {
        try {
            String text = Toml.read(file);
            //noinspection ResultOfMethodCallIgnored
            file.getParentFile().mkdirs();
            String line = "mod." + id + ":" + on;
            String[] lines = text.isEmpty() ? new String[0] : text.split("\n", -1);
            StringBuilder out = new StringBuilder();
            boolean replaced = false;
            for (String existing : lines) {
                int colon = existing.indexOf(':');
                String key = colon < 0 ? "" : existing.substring(0, colon).trim();
                if (key.equals("mod." + id)) {
                    if (!replaced) {
                        out.append(line).append('\n');
                        replaced = true;
                    }
                    continue;
                }
                out.append(existing).append('\n');
            }
            if (!replaced) out.append(line).append('\n');
            Files.write(file.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
