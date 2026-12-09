package dev.horizon.s9;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The little of TOML the app edits: `key = value` lines inside `[section]`. */
final class Toml {
    private Toml() {}

    static String read(File f) {
        try {
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : "";
        } catch (Exception e) {
            return "";
        }
    }

    static void write(File f, String text) throws Exception {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    /** The raw value text, unquoted; "" when the key is absent. */
    static String get(String text, String section, String key) {
        String[] lines = text.split("\n", -1);
        boolean inside = false;
        for (String line : lines) {
            String t = line.trim();
            if (t.startsWith("[")) {
                inside = t.equals("[" + section + "]");
                continue;
            }
            if (!inside || t.startsWith("#")) continue;
            int eq = t.indexOf('=');
            if (eq < 0) continue;
            if (!t.substring(0, eq).trim().equals(key)) continue;
            return unquote(t.substring(eq + 1).trim());
        }
        return "";
    }

    static boolean getBool(String text, String section, String key, boolean fallback) {
        String v = get(text, section, key);
        if (v.isEmpty()) return fallback;
        return v.equalsIgnoreCase("true");
    }

    static int getInt(String text, String section, String key, int fallback) {
        try {
            String v = get(text, section, key);
            return v.isEmpty() ? fallback : Integer.parseInt(v.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Replaces the key in its section, or adds it (and the section) when absent. */
    static String set(String text, String section, String key, String raw) {
        String[] lines = text.isEmpty() ? new String[0] : text.split("\n", -1);
        int header = -1;
        int end = lines.length;
        boolean inside = false;
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.startsWith("[")) {
                if (inside) {
                    end = i;
                    break;
                }
                if (t.equals("[" + section + "]")) {
                    header = i;
                    inside = true;
                }
            } else if (inside && !t.startsWith("#")) {
                int eq = t.indexOf('=');
                if (eq > 0 && t.substring(0, eq).trim().equals(key)) {
                    lines[i] = key + " = " + raw;
                    return String.join("\n", lines);
                }
            }
        }
        StringBuilder out = new StringBuilder();
        if (header < 0) {
            out.append(text);
            if (!text.isEmpty() && !text.endsWith("\n")) out.append('\n');
            out.append('\n').append('[').append(section).append(']').append('\n');
            out.append(key).append(" = ").append(raw).append('\n');
            return out.toString();
        }
        for (int i = 0; i < lines.length; i++) {
            if (i == end) out.append(key).append(" = ").append(raw).append('\n');
            out.append(lines[i]);
            if (i < lines.length - 1) out.append('\n');
        }
        if (end == lines.length) {
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            out.append(key).append(" = ").append(raw).append('\n');
        }
        return out.toString();
    }

    static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Drops one key from its section, leaving everything else (comments included) alone. */
    static String remove(String text, String section, String key) {
        String[] lines = text.split("\n", -1);
        boolean inside = false;
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            String t = line.trim();
            if (t.startsWith("[")) inside = t.equals("[" + section + "]");
            else if (inside && !t.startsWith("#")) {
                int eq = t.indexOf('=');
                if (eq > 0 && t.substring(0, eq).trim().equals(key)) continue;
            }
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private static String unquote(String value) {
        if (value.startsWith("\"")) {
            int end = value.lastIndexOf('"');
            String inner = end > 0 ? value.substring(1, end) : value.substring(1);
            return inner.replace("\\\"", "\"").replace("\\\\", "\\");
        }
        int hash = value.indexOf('#');
        return (hash >= 0 ? value.substring(0, hash) : value).trim();
    }
}
