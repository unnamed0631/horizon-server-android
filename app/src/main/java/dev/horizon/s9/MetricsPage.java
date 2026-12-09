package dev.horizon.s9;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Overview of the supervisor's samples as real graphs, with the current numbers above them. */
final class MetricsPage {
    private final Context context;
    private final Runnable onStart;
    private final LinearLayout content;
    private final LinearLayout offline;
    private final TextView offlineBody;

    private final TextView tpsNow, msptNow, playersNow, ramNow, cpuNow;
    private final TextView gameValue, worldValue, backupsValue, logsValue, restValue, freeValue;
    private final Ui.Bar storageBar;
    private final TextView tpsValue, msptValue, playersValue, ramValue, cpuValue, chunksValue,
            uptimeValue;
    private final Chart tpsChart, msptChart, playersChart, ramChart, cpuChart;

    MetricsPage(Context context, Runnable onStart) {
        this.context = context;
        this.onStart = onStart;
        LinearLayout column = Ui.column(context);
        int p = Ui.dp(context, Ui.MARGIN);
        column.setPadding(p, Ui.dp(context, 4), p, p);

        offline = Ui.card(context);
        offline.addView(Ui.text(context, "Metrics arrive with the server", Ui.H2, Ui.TEXT, true));
        offlineBody = Ui.text(context, "", Ui.SMALL, Ui.MUTED, false);
        offlineBody.setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 12));
        offline.addView(offlineBody);
        offline.addView(Ui.primary(context, "Start server", () -> {
            if (onStart != null) onStart.run();
        }));
        column.addView(offline);

        content = Ui.column(context);
        LinearLayout summary = Ui.card(context);
        LinearLayout row1 = Ui.row(context);
        tpsValue = stat(row1, "TPS");
        msptValue = stat(row1, "MSPT");
        playersValue = stat(row1, "Players");
        summary.addView(row1);
        LinearLayout row2 = Ui.row(context);
        ramValue = stat(row2, "Engine RAM");
        cpuValue = stat(row2, "CPU");
        chunksValue = stat(row2, "Chunks");
        summary.addView(row2);
        uptimeValue = Ui.text(context, "", Ui.SMALL, Ui.MUTED, false);
        uptimeValue.setPadding(0, Ui.dp(context, 8), 0, 0);
        summary.addView(uptimeValue);
        content.addView(summary);

        tpsChart = new Chart(context);
        tpsChart.setUnit("");
        tpsNow = chartCard(content, "TPS", "0 \u2013 20, higher is better", tpsChart);
        msptChart = new Chart(context);
        msptChart.setUnit(" ms");
        msptNow = chartCard(content, "Tick time",
                "average (blue) and P95 (amber), milliseconds; lower is better", msptChart);
        playersChart = new Chart(context);
        playersNow = chartCard(content, "Players online", "", playersChart);
        ramChart = new Chart(context);
        ramChart.setUnit(" MB");
        ramNow = chartCard(content, "Engine RAM", "resident memory, not the address-space budget",
                ramChart);
        cpuChart = new Chart(context);
        cpuChart.setUnit("%");
        cpuNow = chartCard(content, "CPU", "one core is 100%", cpuChart);

        LinearLayout storage = Ui.card(context);
        storage.addView(Ui.text(context, "Storage", Ui.TITLE, Ui.TEXT, true));
        TextView storageNote = Ui.text(context,
                "Game files are shared by every server; the rest is this server's folder.",
                Ui.LABEL, Ui.MUTED, false);
        storageNote.setPadding(0, Ui.dp(context, 2), 0, Ui.dp(context, 8));
        storage.addView(storageNote);
        LinearLayout storageRow1 = Ui.row(context);
        gameValue = stat(storageRow1, "Game files");
        worldValue = stat(storageRow1, "World");
        backupsValue = stat(storageRow1, "Backups");
        storage.addView(storageRow1);
        LinearLayout storageRow2 = Ui.row(context);
        logsValue = stat(storageRow2, "Logs");
        restValue = stat(storageRow2, "Other");
        freeValue = stat(storageRow2, "Free");
        storage.addView(storageRow2);
        storageBar = new Ui.Bar(context);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 4));
        barLp.topMargin = Ui.dp(context, 10);
        storage.addView(storageBar, barLp);
        content.addView(storage);

        TextView note = Ui.text(context,
                "One sample a second, the last ten minutes. The sampler keeps running while the "
                        + "server is paused; it stops when the server stops.",
                Ui.LABEL, Ui.MUTED, false);
        note.setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 8));
        content.addView(note);
        column.addView(content);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(column);
        view = scroll;
    }

    private final View view;

    View view() {
        return view;
    }

    private TextView chartCard(LinearLayout parent, String title, String subtitle, Chart chart) {
        LinearLayout card = Ui.card(context);
        LinearLayout header = Ui.row(context);
        header.addView(Ui.text(context, title, Ui.TITLE, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView now = Ui.text(context, "\u2014", Ui.TITLE, Ui.ACCENT, true);
        header.addView(now);
        card.addView(header);
        if (!subtitle.isEmpty()) {
            TextView sub = Ui.text(context, subtitle, Ui.LABEL, Ui.MUTED, false);
            sub.setPadding(0, Ui.dp(context, 2), 0, Ui.dp(context, 6));
            card.addView(sub);
        }
        card.addView(chart, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 150)));
        parent.addView(card);
        return now;
    }

    private TextView stat(LinearLayout parent, String label) {
        LinearLayout cell = Ui.column(context);
        TextView value = Ui.text(context, "\u2014", Ui.H2, Ui.TEXT, true);
        TextView name = Ui.text(context, label.toUpperCase(), Ui.SECTION, Ui.MUTED, true);
        name.setLetterSpacing(0.08f);
        cell.addView(value);
        cell.addView(name);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = Ui.dp(context, 6);
        parent.addView(cell, lp);
        return value;
    }

    /** Called with every status poll, so the page reacts to Online/Paused/Offline immediately. */
    void setStatus(Status status) {
        boolean reachable = status != null && (status.up()
                || status.state == Status.State.STARTING
                || status.state == Status.State.STOPPING);
        offline.setVisibility(reachable ? View.GONE : View.VISIBLE);
        content.setVisibility(reachable ? View.VISIBLE : View.GONE);
        if (!reachable) {
            String state = status == null ? "Offline" : status.state.label;
            offlineBody.setText(state + ". The sampler runs inside the server, so metrics only "
                    + "exist while it runs. Start it and they appear here within a second.");
            return;
        }
        tpsValue.setText(number(status.tps, "%.1f"));
        msptValue.setText(number(status.msptAvg, "%.1f"));
        playersValue.setText(status.players < 0 ? "\u2014"
                : status.players + (status.maxPlayers > 0 ? "/" + status.maxPlayers : ""));
        ramValue.setText(status.rss > 0 ? Memory.size(status.rss) : "\u2014");
        cpuValue.setText(number(status.cpu, "%.0f"));
        chunksValue.setText(status.chunks < 0 ? "\u2014" : String.valueOf(status.chunks));
        uptimeValue.setText("Up " + Status.duration(status.uptimeSeconds)
                + (status.paused ? "  \u00b7  paused (nobody online)" : ""));
    }

    /** Called with the samples when this tab is open. `metrics` is null when the API didn't answer. */
    void apply(Metrics metrics, Status status) {
        setStatus(status);
        if (metrics == null || metrics.count() == 0) {
            tpsChart.setData(new long[0], new float[0], null, Ui.OK, Ui.WARN);
            msptChart.setData(new long[0], new float[0], null, Ui.ACCENT, Ui.WARN);
            playersChart.setData(new long[0], new float[0], null, Ui.ACCENT, Ui.WARN);
            ramChart.setData(new long[0], new float[0], null, Ui.ACCENT, Ui.WARN);
            cpuChart.setData(new long[0], new float[0], null, Ui.ACCENT, Ui.WARN);
            tpsNow.setText(number(status == null ? Double.NaN : status.tps, "%.1f"));
            msptNow.setText(number(status == null ? Double.NaN : status.msptAvg, "%.1f"));
            playersNow.setText(status == null || status.players < 0 ? "\u2014"
                    : String.valueOf(status.players));
            ramNow.setText(status == null || status.rss <= 0 ? "\u2014"
                    : Memory.size(status.rss));
            cpuNow.setText(number(status == null ? Double.NaN : status.cpu, "%.0f"));
            return;
        }
        long[] times = metrics.times;
        tpsChart.setData(times, metrics.tps, null, Ui.OK, Ui.WARN, 0, 20);
        msptChart.setData(times, metrics.mspt, metrics.msptP95, Ui.ACCENT, Ui.WARN);
        float maxPlayers = status != null && status.maxPlayers > 0
                ? status.maxPlayers : Float.NaN;
        playersChart.setData(times, metrics.players, null, Ui.ACCENT, Ui.WARN, 0, maxPlayers);
        float ramMax = status != null && status.memoryLimitMb > 0
                ? status.memoryLimitMb : Float.NaN;
        ramChart.setData(times, metrics.ramMb, null, Ui.ACCENT, Ui.WARN, 0, ramMax);
        cpuChart.setData(times, metrics.cpu, null, Ui.ACCENT, Ui.WARN, 0, Float.NaN);

        tpsNow.setText(number(metrics.last(metrics.tps), "%.1f"));
        msptNow.setText(number(metrics.last(metrics.mspt), "%.1f"));
        playersNow.setText(number(metrics.last(metrics.players), "%.0f"));
        ramNow.setText(Memory.size((long) (metrics.last(metrics.ramMb) * 1048576f)));
        cpuNow.setText(number(metrics.last(metrics.cpu), "%.0f"));

        String span = Math.max(1, Math.round(metrics.windowSeconds() / 60.0)) + " min";
        tpsChart.setContentDescription("TPS over the last " + span
                + ", now " + number(metrics.last(metrics.tps), "%.1f"));
        msptChart.setContentDescription("Tick time over the last " + span
                + ", average " + number(metrics.last(metrics.mspt), "%.1f") + " milliseconds");
        playersChart.setContentDescription("Players over the last " + span
                + ", now " + number(metrics.last(metrics.players), "%.0f"));
        ramChart.setContentDescription("Engine memory over the last " + span
                + ", now " + Memory.size((long) (metrics.last(metrics.ramMb) * 1048576f)));
        cpuChart.setContentDescription("CPU over the last " + span
                + ", now " + number(metrics.last(metrics.cpu), "%.0f") + " percent");
    }

    /** The folder sizes from the poll; measured on a background thread, never here. */
    void applyStorage(Storage.Snapshot snapshot) {
        if (snapshot == null) return;
        gameValue.setText(Memory.size(snapshot.game));
        worldValue.setText(Memory.size(snapshot.world));
        backupsValue.setText(Memory.size(snapshot.backups));
        logsValue.setText(Memory.size(snapshot.logs));
        restValue.setText(Memory.size(snapshot.rest));
        freeValue.setText(Memory.size(snapshot.free));
        long used = snapshot.server + snapshot.game;
        long total = snapshot.volumeTotal > 0 ? snapshot.volumeTotal : used + snapshot.free;
        float ratio = total <= 0 ? 0 : used / (float) total;
        storageBar.set(ratio, ratio > 0.9f ? Ui.BAD : Ui.ACCENT);
        storageBar.setContentDescription("This app uses " + Memory.size(used) + " of "
                + Memory.size(total));
    }

    private static String number(double value, String format) {
        return Double.isNaN(value) ? "\u2014" : String.format(format, value);
    }
}
