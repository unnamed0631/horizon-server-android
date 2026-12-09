package dev.horizon.s9;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Just enough Markdown for a project's README: headings, lists, bold, italics, inline code and
 * links, as text you can read and select. Images and tables are dropped rather than shown as noise.
 */
final class Markdown {
    private static final Pattern TOKEN = Pattern.compile(
            "\\*\\*(.+?)\\*\\*|`([^`]+)`|\\*(.+?)\\*|\\[([^]]+)]\\([^)]*\\)");

    private Markdown() {}

    static CharSequence render(String markdown, float baseSize) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (markdown == null) return out;
        String text = markdown.replace("\r\n", "\n").replace("\r", "\n");
        boolean codeBlock = false;
        for (String raw : text.split("\n", -1)) {
            String line = raw;
            if (line.trim().startsWith("```")) {
                codeBlock = !codeBlock;
                continue;
            }
            if (line.trim().startsWith("|")) continue;   // tables read as noise in a dialog
            if (line.trim().startsWith("![")) continue;  // images
            if (codeBlock) {
                int start = out.length();
                out.append(line).append('\n');
                out.setSpan(new TypefaceSpan("monospace"), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                out.append('\n');
                continue;
            }
            boolean heading = trimmed.startsWith("#");
            if (heading) {
                trimmed = trimmed.replaceFirst("^#+\\s*", "");
            } else if (trimmed.startsWith(">")) {
                trimmed = trimmed.replaceFirst("^>\\s*", "");
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                trimmed = "\u2022 " + trimmed.substring(2);
            }
            int lineStart = out.length();
            appendInline(out, trimmed);
            if (heading) {
                out.setSpan(new StyleSpan(Typeface.BOLD), lineStart, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            out.append('\n');
        }
        return out;
    }

    private static void appendInline(SpannableStringBuilder out, String line) {
        Matcher m = TOKEN.matcher(line);
        int last = 0;
        while (m.find()) {
            out.append(line, last, m.start());
            String text;
            int style; // 0 plain, 1 bold, 2 code, 3 italic, 4 link
            if (m.group(1) != null) {
                text = m.group(1);
                style = 1;
            } else if (m.group(2) != null) {
                text = m.group(2);
                style = 2;
            } else if (m.group(3) != null) {
                text = m.group(3);
                style = 3;
            } else {
                text = m.group(4);
                style = 4;
            }
            int start = out.length();
            out.append(text);
            int end = out.length();
            if (style == 1) {
                out.setSpan(new StyleSpan(Typeface.BOLD), start, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (style == 2) {
                out.setSpan(new TypefaceSpan("monospace"), start, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (style == 3) {
                out.setSpan(new StyleSpan(Typeface.ITALIC), start, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                out.setSpan(new android.text.style.UnderlineSpan(), start, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        out.append(line, last, line.length());
    }
}
