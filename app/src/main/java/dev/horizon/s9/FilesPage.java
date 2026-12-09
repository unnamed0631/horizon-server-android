package dev.horizon.s9;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The server's own folder, read-mostly: walk into worlds and logs, read a text file, import one,
 * rename, delete. Every path is resolved and checked to stay under the server folder — a browser
 * that can leave it could delete the app's data.
 */
final class FilesPage {
    private static final int MAX_ROWS = 500;
    private static final int MAX_VIEW_BYTES = 256 * 1024;

    private final Activity activity;
    private final String slug;
    private final File root;
    private final LinearLayout list;
    private final TextView pathLabel;
    private final TextView note;
    private final View view;
    private String path = "";

    FilesPage(Activity activity, String slug) {
        this.activity = activity;
        this.slug = slug;
        this.root = Bin.serverDir(activity, slug);
        LinearLayout column = Ui.column(activity);
        int p = Ui.dp(activity, Ui.MARGIN);
        column.setPadding(p, Ui.dp(activity, 4), p, p);

        LinearLayout header = Ui.row(activity);
        header.addView(Ui.text(activity, "Files", Ui.TITLE, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button up = Ui.secondary(activity, "Up", this::up);
        // 42 is MainActivity.REQ_IMPORT: the activity does the copy and tells this page back.
        Button add = Ui.secondary(activity, "Import", () -> activity.startActivityForResult(
                pickIntent(), 42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(activity, 6);
        header.addView(up, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.leftMargin = Ui.dp(activity, 6);
        header.addView(add, lp2);
        column.addView(header);

        pathLabel = Ui.text(activity, "/", Ui.LABEL, Ui.MUTED, false);
        pathLabel.setTypeface(android.graphics.Typeface.MONOSPACE);
        pathLabel.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 8));
        column.addView(pathLabel);

        note = Ui.text(activity, "Tap a folder to open it, a text file to read it. Long-press a file "
                + "for rename and delete. Imported files land in the folder you are looking at.",
                Ui.LABEL, Ui.MUTED, false);
        note.setPadding(0, 0, 0, Ui.dp(activity, 8));
        column.addView(note);

        list = Ui.column(activity);
        column.addView(list);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(column);
        view = scroll;
    }

    private android.content.Intent pickIntent() {
        android.content.Intent intent = new android.content.Intent(
                android.content.Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        return intent;
    }

    View view() {
        return view;
    }

    void refresh() {
        final String at = path;
        pathLabel.setText("/" + at + (at.isEmpty() ? "" : "/"));
        list.removeAllViews();
        list.addView(Ui.loading(activity, "Reading\u2026"));
        new Thread(() -> {
            File dir = resolve(at);
            List<File> entries = new ArrayList<>();
            String problem = null;
            if (dir == null || !dir.isDirectory()) {
                problem = "That folder is not inside this server.";
            } else {
                File[] found = dir.listFiles();
                if (found != null) entries.addAll(Arrays.asList(found));
                entries.sort(Comparator
                        .comparing((File f) -> !f.isDirectory())
                        .thenComparing(f -> f.getName().toLowerCase(Locale.ROOT)));
            }
            final String why = problem;
            activity.runOnUiThread(() -> render(entries, why));
        }, "files-list").start();
    }

    private void render(List<File> entries, String problem) {
        list.removeAllViews();
        if (problem != null) {
            list.addView(Ui.empty(activity, "Not available", problem, "Go up", this::up));
            return;
        }
        if (entries.isEmpty()) {
            list.addView(Ui.empty(activity, "Empty folder",
                    "Nothing here yet. Import a file or go back up.", null, null));
            return;
        }
        int shown = Math.min(entries.size(), MAX_ROWS);
        for (int i = 0; i < shown; i++) list.addView(row(entries.get(i)));
        if (entries.size() > shown) {
            TextView more = Ui.text(activity, (entries.size() - shown) + " more not shown",
                    Ui.LABEL, Ui.MUTED, false);
            more.setPadding(0, Ui.dp(activity, 10), 0, 0);
            list.addView(more);
        }
    }

    private View row(File file) {
        LinearLayout card = Ui.card(activity);
        card.setClickable(true);
        card.setFocusable(true);
        LinearLayout top = Ui.row(activity);
        TextView name = Ui.text(activity, file.isDirectory() ? file.getName() + "/" : file.getName(),
                Ui.BODY, Ui.TEXT, file.isDirectory());
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        top.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView size = Ui.text(activity, file.isDirectory() ? "folder" : Memory.size(file.length()),
                Ui.LABEL, Ui.MUTED, false);
        top.addView(size);
        card.addView(top);
        TextView when = Ui.text(activity, new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                .format(new Date(file.lastModified())), Ui.LABEL, Ui.MUTED, false);
        when.setPadding(0, Ui.dp(activity, 4), 0, 0);
        card.addView(when);
        card.setContentDescription(file.getName() + ", "
                + (file.isDirectory() ? "folder" : Memory.size(file.length())));
        card.setOnClickListener(v -> {
            if (file.isDirectory()) open(file);
            else view(file);
        });
        card.setOnLongClickListener(v -> {
            menu(file);
            return true;
        });
        return card;
    }

    private void open(File file) {
        String relative = relative(file);
        if (relative == null) {
            toast("That folder is outside this server");
            return;
        }
        path = relative;
        refresh();
    }

    private void up() {
        int slash = path.lastIndexOf('/');
        path = slash <= 0 ? "" : path.substring(0, slash);
        refresh();
    }

    private void view(File file) {
        if (file.length() > MAX_VIEW_BYTES && !looksText(file)) {
            toast("Too big to show (" + Memory.size(file.length()) + ")");
            return;
        }
        final File target = file;
        new Thread(() -> {
            byte[] bytes = new byte[(int) Math.min(target.length(), MAX_VIEW_BYTES)];
            int read = 0;
            try (FileInputStream in = new FileInputStream(target)) {
                while (read < bytes.length) {
                    int n = in.read(bytes, read, bytes.length - read);
                    if (n < 0) break;
                    read += n;
                }
            } catch (Exception e) {
                read = 0;
            }
            String text = new String(bytes, 0, read, java.nio.charset.StandardCharsets.UTF_8);
            boolean truncated = target.length() > MAX_VIEW_BYTES;
            activity.runOnUiThread(() -> showText(target.getName(), text, truncated));
        }, "files-view").start();
    }

    private void showText(String name, String text, boolean truncated) {
        TextView body = Ui.text(activity, text, Ui.LABEL, Ui.TEXT, false);
        body.setTypeface(android.graphics.Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8),
                Ui.dp(activity, 12), Ui.dp(activity, 8));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        new AlertDialog.Builder(activity)
                .setTitle(name + (truncated ? " (first 256 KB)" : ""))
                .setView(scroll)
                .setPositiveButton("Close", null)
                .show();
    }

    private void menu(File file) {
        String[] actions = file.isDirectory()
                ? new String[]{"Delete folder (must be empty)"}
                : new String[]{"Rename", "Delete"};
        new AlertDialog.Builder(activity)
                .setTitle(file.getName())
                .setItems(actions, (d, which) -> {
                    if (file.isDirectory()) confirmDelete(file);
                    else if (which == 0) rename(file);
                    else confirmDelete(file);
                })
                .show();
    }

    private void rename(File file) {
        EditText name = Ui.field(activity, "New name", file.getName());
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        int p = Ui.dp(activity, Ui.MARGIN);
        LinearLayout box = Ui.column(activity);
        box.setPadding(p, p, p, p);
        box.addView(name);
        new AlertDialog.Builder(activity)
                .setTitle("Rename")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Rename", (d, w) -> {
                    String next = name.getText().toString().trim();
                    if (next.isEmpty() || next.contains("/") || next.contains("\\")
                            || next.equals(".") || next.equals("..")) {
                        toast("That is not a usable name");
                        return;
                    }
                    File target = new File(file.getParentFile(), next);
                    if (target.exists()) {
                        toast("Something with that name already exists");
                        return;
                    }
                    if (file.renameTo(target)) {
                        Storage.invalidate(slug);
                        refresh();
                    } else {
                        toast("Could not rename it");
                    }
                })
                .show();
    }

    private void confirmDelete(File file) {
        new AlertDialog.Builder(activity)
                .setTitle("Delete " + file.getName() + "?")
                .setMessage("It is removed from the server folder. This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    if (deleteTree(file)) {
                        Storage.invalidate(slug);
                        refresh();
                    } else {
                        toast("Could not delete it (a folder must be empty)");
                    }
                })
                .show();
    }

    private static boolean deleteTree(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null || children.length > 0) return false;
        }
        return file.delete();
    }

    void importPicked(Uri uri) {
        final String at = path;
        final String fallback = "imported-" + System.currentTimeMillis() + ".bin";
        new Thread(() -> {
            String name = Imports.name(activity, uri, fallback);
            String error = null;
            try {
                File dir = resolve(at);
                if (dir == null) throw new IllegalStateException("the folder moved");
                Imports.copy(activity, uri, dir, unique(dir, name));
            } catch (Exception e) {
                error = "Could not import: " + e.getMessage();
                Log.add(slug, "!! " + error);
            }
            final String why = error;
            activity.runOnUiThread(() -> {
                if (why != null) toast(why);
                else {
                    Storage.invalidate(slug);
                    toast("Imported");
                }
                refresh();
            });
        }, "files-import").start();
    }

    /** `name (2).zip` when something already has that name: an import must not overwrite. */
    private static String unique(File dir, String name) {
        if (!new File(dir, name).exists()) return name;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 2; n < 1000; n++) {
            String candidate = base + " (" + n + ")" + ext;
            if (!new File(dir, candidate).exists()) return candidate;
        }
        return name;
    }

    /** A path under the server folder, or null when it would escape it. */
    private File resolve(String relative) {
        try {
            File rootCanonical = root.getCanonicalFile();
            File candidate = relative == null || relative.isEmpty()
                    ? rootCanonical : new File(rootCanonical, relative).getCanonicalFile();
            String prefix = rootCanonical.getPath() + File.separator;
            if (!candidate.getPath().equals(rootCanonical.getPath())
                    && !candidate.getPath().startsWith(prefix)) return null;
            return candidate;
        } catch (Exception e) {
            return null;
        }
    }

    private String relative(File file) {
        try {
            String prefix = root.getCanonicalPath() + File.separator;
            String full = file.getCanonicalPath();
            if (!full.startsWith(prefix)) return null;
            return full.substring(prefix.length());
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean looksText(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".txt") || name.endsWith(".json") || name.endsWith(".log")
                || name.endsWith(".toml") || name.endsWith(".yml") || name.endsWith(".properties")
                || name.endsWith(".md") || name.endsWith(".csv") || name.endsWith(".conf");
    }

    private void toast(String text) {
        android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_SHORT).show();
    }
}
