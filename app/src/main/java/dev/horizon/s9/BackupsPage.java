package dev.horizon.s9;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The server's backups: make one, apply one, delete one. Applying works stopped or running. */
final class BackupsPage {
    private final Activity activity;
    private final String slug;
    private final LinearLayout list;
    private final TextView note;
    private final Button create;
    private final View view;

    BackupsPage(Activity activity, String slug) {
        this.activity = activity;
        this.slug = slug;
        LinearLayout column = Ui.column(activity);
        int p = Ui.dp(activity, Ui.MARGIN);
        column.setPadding(p, Ui.dp(activity, 4), p, p);

        LinearLayout header = Ui.row(activity);
        header.addView(Ui.text(activity, "Backups", Ui.TITLE, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        create = Ui.primary(activity, "Back up now", this::create);
        header.addView(create);
        column.addView(header);

        note = Ui.text(activity, "Applying a backup replaces the current world and keeps it in "
                + "backups/. The server restarts on the restored world if it is running.",
                Ui.LABEL, Ui.MUTED, false);
        note.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 8));
        column.addView(note);

        list = Ui.column(activity);
        column.addView(list);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(column);
        view = scroll;
    }

    View view() {
        return view;
    }

    void refresh() {
        list.removeAllViews();
        File dir = new File(Bin.serverDir(activity, slug), "backups");
        File[] found = dir.listFiles((d, name) -> name.endsWith(".zip"));
        if (found == null || found.length == 0) {
            list.addView(Ui.empty(activity, "No backups yet",
                    "A backup is one zip with the world, server.toml and the player lists. "
                            + "Back up now writes one here; it can be applied with one tap.",
                    null, null));
            return;
        }
        List<File> backups = new ArrayList<>(Arrays.asList(found));
        backups.sort(Comparator.comparing(File::getName).reversed());
        for (File backup : backups) {
            list.addView(card(backup));
        }
    }

    private View card(File backup) {
        LinearLayout card = Ui.card(activity);
        LinearLayout top = Ui.row(activity);
        TextView title = Ui.text(activity, title(backup), Ui.TITLE, Ui.TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView size = Ui.text(activity, Memory.size(backup.length()), Ui.LABEL, Ui.MUTED, false);
        top.addView(size);
        card.addView(top);

        TextView when = Ui.text(activity, kind(backup), Ui.LABEL, Ui.MUTED, false);
        when.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 10));
        card.addView(when);

        LinearLayout actions = Ui.row(activity);
        Button apply = Ui.secondary(activity, "Apply", () -> confirmApply(backup));
        Button delete = Ui.danger(activity, "Delete", () -> confirmDelete(backup));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = Ui.dp(activity, 8);
        actions.addView(apply, lp);
        actions.addView(delete, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(actions);
        return card;
    }

    private void create() {
        create.setEnabled(false);
        note.setText("Backing up\u2026");
        new Thread(() -> {
            int code;
            try {
                File dir = Bin.serverDir(activity, slug);
                if (Api.status(dir) == null && EngineControl.running(dir)) {
                    Log.add(slug, "!! an engine is outliving its supervisor; stop it first");
                    code = -1;
                    throw new IllegalStateException("an engine is still running");
                }
                StringBuilder out = new StringBuilder();
                code = Bin.run(Bin.serverCommand(activity, slug, "backup"),
                        line -> out.append(line).append('\n'));
                String text = out.toString().trim();
                if (!text.isEmpty()) {
                    for (String line : text.split("\n")) Log.add(slug, line);
                }
            } catch (Exception e) {
                Log.add(slug, "!! backup failed: " + e);
                code = -1;
            }
            final int result = code;
            activity.runOnUiThread(() -> {
                create.setEnabled(true);
                note.setText("Applying a backup replaces the current world and keeps it in "
                        + "backups/. The server restarts on the restored world if it is running.");
                refresh();
                toast(result == 0 ? "Backup created" : "Backup failed; see the console");
            });
        }, "backup-create").start();
    }

    private void confirmApply(File backup) {
        new AlertDialog.Builder(activity)
                .setTitle("Apply this backup?")
                .setMessage("The server's world is replaced with " + title(backup) + ". The world it "
                        + "replaces is kept in backups/. If the server runs, it restarts.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", (d, w) -> apply(backup))
                .show();
    }

    private void apply(File backup) {
        note.setText("Applying " + title(backup) + "\u2026 the console has the details.");
        create.setEnabled(false);
        new Thread(() -> {
            int code;
            try {
                File dir = Bin.serverDir(activity, slug);
                if (Api.status(dir) == null && EngineControl.running(dir)) {
                    Log.add(slug, "!! an engine is outliving its supervisor; stop it first");
                    code = -1;
                    throw new IllegalStateException("an engine is still running");
                }
                StringBuilder out = new StringBuilder();
                code = Bin.run(Bin.serverCommand(activity, slug,
                                "restore", backup.getName(), "--yes"),
                        line -> out.append(line).append('\n'));
                String text = out.toString().trim();
                if (!text.isEmpty()) {
                    for (String line : text.split("\n")) Log.add(slug, line);
                }
            } catch (Exception e) {
                Log.add(slug, "!! restore failed: " + e);
                code = -1;
            }
            final int result = code;
            activity.runOnUiThread(() -> {
                create.setEnabled(true);
                note.setText("Applying a backup replaces the current world and keeps it in "
                        + "backups/. The server restarts on the restored world if it is running.");
                refresh();
                toast(result == 0 ? "Backup applied" : "Restore failed; see the console");
            });
        }, "backup-apply").start();
    }

    private void confirmDelete(File backup) {
        new AlertDialog.Builder(activity)
                .setTitle("Delete this backup?")
                .setMessage(title(backup) + " is removed from backups/. This cannot be "
                        + "undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    if (backup.delete()) {
                        toast("Backup deleted");
                    } else {
                        toast("Could not delete the backup");
                    }
                    refresh();
                })
                .show();
    }

    private void toast(String text) {
        android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** The backup names are UTC; the file's modification time is what the phone shows. */
    private static String title(File backup) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                .format(new Date(backup.lastModified()));
    }

    /** What the backup was called: `auto`, `manual`, or the name the owner gave. */
    private static String kind(File backup) {
        String name = base(backup);
        if (name.length() > 20 && name.charAt(19) == '-') return name.substring(20) + " backup";
        return "backup";
    }

    private static String base(File backup) {
        String name = backup.getName();
        return name.endsWith(".zip") ? name.substring(0, name.length() - 4) : name;
    }
}
