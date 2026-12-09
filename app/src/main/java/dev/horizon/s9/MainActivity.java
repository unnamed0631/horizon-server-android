package dev.horizon.s9;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The app: a list of servers on this phone, then one server's dashboard (Overview, Console,
 * Metrics, Backups) and its config. Framework views only; no server is ever started without a tap.
 */
public class MainActivity extends Activity {
    private static final String ROUTE_LIST = "list";
    private static final String ROUTE_SERVER = "server";
    private static final String ROUTE_CONFIG = "config";
    private static final String[] TABS = {"Overview", "Console", "Metrics", "Backups"};
    private static final String[] GLYPHS = {"\u25c9", "\u2261", "\u25a4", "\u21ba"};
    private static final String PREFS = "horizon";

    private LinearLayout topBar;
    private TextView title, subtitle;
    private FrameLayout body;
    private LinearLayout nav;
    private final TextView[] navLabels = new TextView[TABS.length];
    private final TextView[] navGlyphs = new TextView[TABS.length];

    private int topInset, bottomInset;
    private String route = ROUTE_LIST;
    private String slug;
    private String configReturn = ROUTE_LIST;
    private int tab;
    private boolean configDirty;

    private final Map<String, Card> cards = new LinkedHashMap<>();
    private TextView installLabel;
    private boolean builtInstalling;
    private String builtError = "";

    private final Handler main = new Handler(Looper.getMainLooper());
    private ScheduledExecutorService poll;
    private ScheduledFuture<?> pollFuture;
    private Status lastStatus;
    private ConfigForm configForm;
    private MetricsPage metricsPage;
    private BackupsPage backupsPage;
    private FilesPage filesPage;
    private ModsPage modsPage;

    // Console
    private ListView consoleList;
    private TextView consoleEmpty;
    private Lines consoleAdapter;
    private final ArrayList<String> consoleLines = new ArrayList<>();
    private final ArrayList<String> pendingLines = new ArrayList<>();
    private boolean consoleFlushPosted;
    private boolean autoScroll = true;
    private TextView latestButton;
    private EditText consoleInput;
    private LinearLayout consoleChips;
    private Consumer<String> consoleSink;
    private int historyCursor;


    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        Log.init(this);
        Servers.migrate(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Ui.SURFACE);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        setContentView(shell());

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }

        if (bundle != null) {
            route = bundle.getString("route", ROUTE_LIST);
            slug = bundle.getString("slug");
            tab = bundle.getInt("tab", 0);
            String back = bundle.getString("configReturn", ROUTE_LIST);
            configReturn = ROUTE_SERVER.equals(back) ? ROUTE_SERVER : ROUTE_LIST;
        }
        if (!ROUTE_LIST.equals(route) && (slug == null || !Servers.exists(this, slug))) {
            route = ROUTE_LIST;
        }
        if (ROUTE_LIST.equals(route)) showList();
        else if (ROUTE_CONFIG.equals(route)) showConfig(ROUTE_LIST);
        else showServer();

        poll = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "status-poll");
            t.setDaemon(true);
            return t;
        });
        Setup.onChange = this::onSetupChanged;
        new Thread(() -> Setup.ensure(this), "setup").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        startPolling();
    }

    @Override
    protected void onPause() {
        stopPolling();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopPolling();
        Setup.onChange = null;
        if (poll != null) poll.shutdownNow();
        if (consoleSink != null) Log.forget(consoleSink);
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("route", route);
        out.putString("slug", slug);
        out.putInt("tab", tab);
        out.putString("configReturn", configReturn);
    }

    @Override
    public void onBackPressed() {
        if (ROUTE_CONFIG.equals(route)) {
            leaveConfig();
        } else if (ROUTE_SERVER.equals(route)) {
            if (!leavePage()) showList();
        } else {
            super.onBackPressed();
        }
    }

    // ---- shell --------------------------------------------------------

    private View shell() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        topBar = Ui.row(this);
        body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        nav = Ui.row(this);
        nav.setBackgroundColor(Ui.SURFACE);
        nav.setVisibility(View.GONE);
        root.addView(nav);

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            topInset = insets.getSystemWindowInsetTop();
            bottomInset = insets.getSystemWindowInsetBottom();
            applyInsets();
            return insets;
        });
        return root;
    }

    private void applyInsets() {
        if (topBar == null || nav == null) return;
        topBar.setPadding(Ui.dp(this, Ui.MARGIN), Ui.dp(this, 10) + topInset,
                Ui.dp(this, Ui.MARGIN), Ui.dp(this, 10));
        if (nav.getVisibility() == View.VISIBLE) {
            nav.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6) + bottomInset);
            body.setPadding(0, 0, 0, 0);
        } else {
            nav.setPadding(0, 0, 0, 0);
            body.setPadding(0, 0, 0, bottomInset);
        }
    }

    private void setTop(String heading, String sub, boolean back, View... actions) {
        topBar.removeAllViews();
        if (back) {
            topBar.addView(Ui.icon(this, "\u2039", 30, "Back", this::backOrExit));
        }
        LinearLayout titles = Ui.column(this);
        title = Ui.text(this, heading, back ? Ui.H2 : Ui.H1, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(title);
        if (sub != null && !sub.isEmpty()) {
            subtitle = Ui.text(this, sub, Ui.LABEL, Ui.MUTED, false);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            titles.addView(subtitle);
        } else {
            subtitle = null;
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (back) lp.leftMargin = Ui.dp(this, 4);
        topBar.addView(titles, lp);
        for (View action : actions) topBar.addView(action);
    }

    private void backOrExit() {
        if (ROUTE_CONFIG.equals(route)) leaveConfig();
        else if (ROUTE_SERVER.equals(route)) {
            if (!leavePage()) showList();
        } else finish();
    }

    /** The shell needs one top bar above the body. */
    private void installTopBar() {
        if (topBar.getParent() != null) return;
        LinearLayout root = (LinearLayout) body.getParent();
        if (root == null) return;
        root.addView(topBar, 0, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void buildNav() {
        nav.removeAllViews();
        nav.setBackgroundColor(Ui.SURFACE);
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;
            LinearLayout item = Ui.column(this);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            item.setMinimumHeight(Ui.dp(this, 56));
            item.setContentDescription(TABS[i]);
            TextView glyph = Ui.text(this, GLYPHS[i], 18, Ui.MUTED, false);
            glyph.setGravity(Gravity.CENTER);
            TextView label = Ui.text(this, TABS[i], Ui.SECTION, Ui.MUTED, true);
            label.setGravity(Gravity.CENTER);
            label.setLetterSpacing(0.08f);
            item.addView(glyph);
            item.addView(label);
            item.setOnClickListener(v -> selectTab(index));
            navGlyphs[i] = glyph;
            navLabels[i] = label;
            nav.addView(item, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        nav.setVisibility(View.VISIBLE);
        applyInsets();
    }

    private void selectTab(int index) {
        tab = index;
        // Files (4) and Mods (5) are pages opened from Overview: Overview stays the lit tab, and
        // Back returns there instead of leaving the server.
        int lit = index >= 4 ? 0 : index;
        for (int i = 0; i < navLabels.length; i++) {
            boolean on = i == lit;
            navLabels[i].setTextColor(on ? Ui.TEXT : Ui.MUTED);
            navGlyphs[i].setTextColor(on ? Ui.ACCENT : Ui.MUTED);
        }
        if (!ROUTE_SERVER.equals(route)) return;
        showDashboardTab(index);
    }

    /** Back from a content page: Overview first, then the list. */
    private boolean leavePage() {
        if (tab >= 4) {
            selectTab(0);
            return true;
        }
        return false;
    }

    // ---- list ---------------------------------------------------------

    private void showList() {
        route = ROUTE_LIST;
        slug = null;
        lastStatus = null;
        configDirty = false;
        unregisterConsole();
        setTop("Servers", Servers.slugs(this).size() + " on this phone", false,
                Ui.icon(this, "+", "Create a server", this::newServerDialog));
        installTopBar();
        body.removeAllViews();
        nav.setVisibility(View.GONE);
        cards.clear();
        installLabel = null;
        configForm = null;

        ScrollView scroll = new ScrollView(this);
        LinearLayout column = Ui.column(this);
        column.setPadding(Ui.dp(this, Ui.MARGIN), Ui.dp(this, 4),
                Ui.dp(this, Ui.MARGIN), Ui.dp(this, Ui.MARGIN));
        scroll.addView(column);
        body.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyInsets();

        builtInstalling = Setup.installing();
        builtError = Setup.error();
        boolean installed = Setup.installed(this);
        if (builtInstalling) column.addView(installCard());
        else if (!installed) column.addView(downloadCard());
        if (!builtError.isEmpty()) column.addView(errorCard());

        List<String> slugs = Servers.slugs(this);
        if (slugs.isEmpty() && !builtInstalling && installed) {
            column.addView(Ui.empty(this, "No servers yet",
                    "A server runs on this phone as a foreground service: it keeps running with the "
                            + "screen off. Create one and press Start when you are ready.",
                    "Create a server", this::newServerDialog));
        } else {
            for (String name : slugs) {
                Card card = new Card(name);
                cards.put(name, card);
                column.addView(card.view);
            }
        }
        if (installed && !builtInstalling) column.addView(gameFilesCard());
        if (slugs.isEmpty() && builtInstalling) {
            TextView note = Ui.text(this, "Your first server is created as soon as the download "
                    + "finishes.", Ui.SMALL, Ui.MUTED, false);
            note.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), 0);
            column.addView(note);
        }
        pollNow();
    }

    /**
     * First run: the game files, shown as a decision instead of a download that already started.
     * A dropdown even with one version, so the list is the place that grows.
     */
    private View downloadCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Game files", Ui.H2, Ui.TEXT, true));
        TextView what = Ui.text(this, "One prepared copy is shared by every server on this phone. "
                + "Nothing downloads until you tap the button; it is about 150 MB from Mojang and "
                + "takes a few minutes. There is no sound or controller data in a server build.",
                Ui.SMALL, Ui.MUTED, false);
        what.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        card.addView(what);

        final List<Versions.Entry> entries = Versions.all();
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) labels[i] = entries.get(i).label();
        Spinner version = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        version.setAdapter(adapter);
        String selected = Versions.selectedId(this);
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(selected)) version.setSelection(i);
        }
        version.setContentDescription("Game version");
        final TextView size = Ui.text(this, "Download size "
                + Memory.size(entries.get(0).downloadBytes)
                + "  \u00b7  installed once, used by every server", Ui.LABEL, Ui.MUTED, false);
        version.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Versions.select(MainActivity.this, entries.get(position).id);
                size.setText("Download size " + Memory.size(entries.get(position).downloadBytes)
                        + "  \u00b7  installed once, used by every server");
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        LinearLayout pick = Ui.settingRow(this, "Version", null);
        pick.addView(version);
        card.addView(pick);

        size.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        card.addView(size);

        card.addView(Ui.primary(this, "Download game files", () -> {
            Setup.downloadNow(this);
            toast("Downloading game files");
            showList();
        }));
        return card;
    }

    /** True while any server is up or on its way: replacing the game files then is not safe. */
    private boolean anyServerRunning() {
        for (String other : Servers.slugs(this)) {
            if (ServerService.processAlive(other) || ServerService.starting(other)
                    || ServerService.stopping(other)) return true;
        }
        return false;
    }

    /** Installed state: the version and a way to fetch it again (a repair, or a new version). */
    private View gameFilesCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Game files", Ui.TITLE, Ui.MUTED, true));
        final List<Versions.Entry> entries = Versions.all();
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) labels[i] = entries.get(i).label();
        Spinner version = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        version.setAdapter(adapter);
        String selected = Versions.selectedId(this);
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(selected)) version.setSelection(i);
        }
        version.setContentDescription("Game version");
        version.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Versions.select(MainActivity.this, entries.get(position).id);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        LinearLayout row = Ui.row(this);
        row.addView(version, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button again = Ui.secondary(this, "Re-download", () -> {
            if (anyServerRunning()) {
                toast("Stop the servers first: the download replaces the files they read");
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Download the game files again?")
                    .setMessage("About " + Memory.size(entries.get(
                            Math.max(0, version.getSelectedItemPosition())).downloadBytes)
                            + " from Mojang. Every server is stopped, so nothing is reading the "
                            + "files while they are replaced.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Download", (d, w) -> {
                        Setup.downloadNow(this);
                        showList();
                    })
                    .show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(again, lp);
        card.addView(row);
        TextView note = Ui.text(this, "Installed, no sound or controller data. Every server here "
                + "shares this one copy.", Ui.LABEL, Ui.MUTED, false);
        note.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(note);
        return card;
    }

    private View installCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Downloading Minecraft " + Versions.selectedId(this),
                Ui.H2, Ui.TEXT, true));
        TextView what = Ui.text(this, "You can put the phone down; the download continues while the "
                + "screen is off. Back asks before it cancels.", Ui.SMALL, Ui.MUTED, false);
        what.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        card.addView(what);
        LinearLayout loading = Ui.row(this);
        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        bar.getIndeterminateDrawable().setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        loading.addView(bar, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        installLabel = Ui.text(this, Setup.statusLine().isEmpty()
                ? "Preparing" : Setup.statusLine(), Ui.SMALL, Ui.TEXT, false);
        installLabel.setPadding(Ui.dp(this, 12), 0, 0, 0);
        loading.addView(installLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(loading);
        Button cancel = Ui.secondary(this, "Cancel download", () -> {
            Setup.cancel();
            showList();
        });
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cancelLp.topMargin = Ui.dp(this, Ui.GAP);
        card.addView(cancel, cancelLp);
        return card;
    }

    private View errorCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Setup failed", Ui.H2, Ui.BAD, true));
        TextView why = Ui.text(this, Setup.error(), Ui.SMALL, Ui.TEXT, false);
        why.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        card.addView(why);
        card.addView(Ui.primary(this, "Try again", () -> Setup.retry(this)));
        return card;
    }

    private final class Card {
        final String name;
        final LinearLayout view;
        final View dot;
        final TextView title, state, detail;
        final Ui.Bar bar;
        final TextView memory;
        final Button action;
        Status status;

        Card(String slug) {
            name = slug;
            view = Ui.card(MainActivity.this);
            view.setClickable(true);
            view.setFocusable(true);
            view.setContentDescription("Open " + Servers.displayName(MainActivity.this, slug));
            view.setOnClickListener(v -> openServer(name));

            LinearLayout top = Ui.row(MainActivity.this);
            dot = new View(MainActivity.this);
            top.addView(dot, new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 10),
                    Ui.dp(MainActivity.this, 10)));
            title = Ui.text(MainActivity.this, Servers.displayName(MainActivity.this, slug),
                    Ui.TITLE, Ui.TEXT, true);
            title.setPadding(Ui.dp(MainActivity.this, 10), 0, 0, 0);
            top.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            state = Ui.text(MainActivity.this, "Offline", Ui.SMALL, Ui.MUTED, true);
            top.addView(state);
            view.addView(top);

            detail = Ui.text(MainActivity.this, "", Ui.LABEL, Ui.MUTED, false);
            detail.setPadding(0, Ui.dp(MainActivity.this, 6), 0, 0);
            detail.setSingleLine(true);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            view.addView(detail);

            LinearLayout numbers = Ui.row(MainActivity.this);
            numbers.setPadding(0, Ui.dp(MainActivity.this, 8), 0, Ui.dp(MainActivity.this, 8));
            memory = Ui.text(MainActivity.this, "", Ui.LABEL, Ui.MUTED, false);
            numbers.addView(memory, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            view.addView(numbers);

            bar = new Ui.Bar(MainActivity.this);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(MainActivity.this, 4));
            barLp.bottomMargin = Ui.dp(MainActivity.this, 12);
            view.addView(bar, barLp);

            LinearLayout actions = Ui.row(MainActivity.this);
            action = Ui.primary(MainActivity.this, "Start", () -> toggle(name));
            actions.addView(action, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView gear = Ui.icon(MainActivity.this, "\u2699",
                    "Configure " + Servers.displayName(MainActivity.this, slug),
                    () -> openConfig(name, ROUTE_LIST));
            LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(
                    Ui.dp(MainActivity.this, 48), Ui.dp(MainActivity.this, 48));
            gearLp.leftMargin = Ui.dp(MainActivity.this, 8);
            actions.addView(gear, gearLp);
            view.addView(actions);
        }

        void bind(Status s) {
            status = s;
            title.setText(Servers.displayName(MainActivity.this, name));
            state.setText(s.state.label);
            state.setTextColor(s.colour());
            dot.setBackground(Ui.rounded(MainActivity.this, s.colour(), 5));
            if (s.needsAttention() && !s.detail.isEmpty()) {
                detail.setText(s.detail);
                detail.setTextColor(Ui.BAD);
            } else if (s.state == Status.State.INSTALLING) {
                detail.setText(s.detail.isEmpty() ? "Setting up" : s.detail);
                detail.setTextColor(Ui.WARN);
            } else {
                detail.setText(lanAddress() + ":" + s.port
                        + (s.motd.isEmpty() ? "" : "  \u00b7  " + s.motd));
                detail.setTextColor(Ui.MUTED);
            }
            String players = s.players < 0 ? "no players"
                    : s.players == 0 ? "nobody online"
                    : s.players + (s.maxPlayers > 0 ? " / " + s.maxPlayers : "") + " online";
            String ram = s.rss > 0 ? "RAM " + Memory.size(s.rss)
                    + (s.memoryLimitMb > 0 ? " / " + Memory.mbLabel(s.memoryLimitMb) : "")
                    : "RAM \u2014";
            String up = s.up() || s.state == Status.State.STARTING
                    ? "up " + Status.duration(s.uptimeSeconds) : "";
            String idle = s.idleCountdown();
            memory.setText(players + "  \u00b7  " + ram + (up.isEmpty() ? "" : "  \u00b7  " + up)
                    + (idle.isEmpty() ? "" : "  \u00b7  " + idle));
            if (s.memoryLimitMb > 0) {
                bar.setVisibility(View.VISIBLE);
                float ratio = s.rss <= 0 ? 0 : s.rss / (s.memoryLimitMb * 1048576f);
                bar.set(ratio, ratio > 0.9f ? Ui.BAD : Ui.ACCENT);
            } else {
                bar.setVisibility(View.GONE);
            }
            view.setContentDescription(Servers.displayName(MainActivity.this, name) + ", "
                    + s.state.label + ", " + players + ", " + ram);
            boolean runningish = s.up() || s.state == Status.State.STARTING
                    || s.state == Status.State.STOPPING;
            action.setText(runningish ? "Stop" : "Start");
            action.setEnabled(s.state != Status.State.INSTALLING);
            action.setAlpha(s.state == Status.State.INSTALLING ? 0.5f : 1f);
        }
    }

    private void toggle(String slug) {
        Status status = cards.containsKey(slug) ? cards.get(slug).status
                : slug.equals(this.slug) ? lastStatus : null;
        boolean runningish = status != null && (status.up()
                || status.state == Status.State.STARTING
                || status.state == Status.State.STOPPING);
        Card card = cards.get(slug);
        Status shown = card == null ? lastStatus : card.status;
        if (!runningish) {
            ServerService.start(this, slug);
            if (shown != null && shown.slug.equals(slug)) {
                shown.state = Status.State.STARTING;
                shown.detail = "Starting";
                if (card != null) card.bind(shown);
            }
            Log.add(slug, "> start requested");
        } else {
            ServerService.stop(this, slug);
            if (shown != null && shown.slug.equals(slug)) {
                shown.state = Status.State.STOPPING;
                shown.detail = "Stopping";
                if (card != null) card.bind(shown);
            }
            Log.add(slug, "> stop requested");
        }
    }

    // ---- dashboard ----------------------------------------------------

    private FrameLayout dashboard;
    private LinearLayout overviewBox;
    private TextView ovState, ovDetail, ovPlayers, ovAddress, ovTps, ovRam, ovCpu, ovUptime,
            ovIdle, ovMemory, ovFree;
    private View ovDot;
    private Ui.Bar ovBar;
    private Button ovPrimary, ovRestart;

    private void openServer(String name) {
        slug = name;
        tab = 0;
        showServer();
    }

    private void showServer() {
        if (slug == null || !Servers.exists(this, slug)) {
            showList();
            return;
        }
        route = ROUTE_SERVER;
        setTop(Servers.displayName(this, slug), "Server", true,
                Ui.icon(this, "\u2699", "Configure this server",
                        () -> openConfig(slug, ROUTE_SERVER)));
        installTopBar();
        body.removeAllViews();
        dashboard = new FrameLayout(this);
        body.addView(dashboard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildNav();

        overviewBox = buildOverview();
        View console = buildConsole();
        metricsPage = new MetricsPage(this, () -> ServerService.start(this, slug));
        backupsPage = new BackupsPage(this, slug);
        filesPage = new FilesPage(this, slug);
        modsPage = new ModsPage(this, slug, () -> lastStatus != null
                && (lastStatus.up() || lastStatus.state == Status.State.STARTING
                || lastStatus.state == Status.State.STOPPING));
        dashboard.addView(overviewBox);
        dashboard.addView(console);
        dashboard.addView(metricsPage.view());
        dashboard.addView(backupsPage.view());
        dashboard.addView(filesPage.view());
        dashboard.addView(modsPage.view());
        if (tab > 5) tab = 0;
        selectTab(tab);
        pollNow();
    }

    private void showDashboardTab(int index) {
        if (dashboard == null || dashboard.getChildCount() != 6) return;
        for (int i = 0; i < dashboard.getChildCount(); i++) {
            dashboard.getChildAt(i).setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        Ui.fadeIn(dashboard.getChildAt(index));
        if (index == 1) {
            consoleList.post(() -> {
                if (autoScroll && consoleAdapter != null) {
                    consoleList.setSelection(consoleAdapter.getCount() - 1);
                }
            });
        }
        if (index == 2) {
            if (metricsPage != null) metricsPage.setStatus(lastStatus);
            pollNow();
        }
        if (index == 3 && backupsPage != null) backupsPage.refresh();
        if (index == 4 && filesPage != null) filesPage.refresh();
        if (index == 5 && modsPage != null) modsPage.refresh();
    }

    private LinearLayout buildOverview() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout column = Ui.column(this);
        column.setPadding(Ui.dp(this, Ui.MARGIN), Ui.dp(this, 4),
                Ui.dp(this, Ui.MARGIN), Ui.dp(this, Ui.MARGIN));
        scroll.addView(column);

        LinearLayout status = Ui.card(this);
        LinearLayout top = Ui.row(this);
        ovDot = new View(this);
        ovDot.setBackground(Ui.rounded(this, Ui.MUTED, 6));
        top.addView(ovDot, new LinearLayout.LayoutParams(Ui.dp(this, 12), Ui.dp(this, 12)));
        ovState = Ui.text(this, "Offline", Ui.H2, Ui.TEXT, true);
        ovState.setPadding(Ui.dp(this, 10), 0, 0, 0);
        top.addView(ovState, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ovPlayers = Ui.text(this, "", Ui.SMALL, Ui.MUTED, false);
        top.addView(ovPlayers);
        status.addView(top);

        ovDetail = Ui.text(this, "", Ui.SMALL, Ui.MUTED, false);
        ovDetail.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        status.addView(ovDetail);
        ovAddress = Ui.text(this, "", Ui.SMALL, Ui.MUTED, false);
        ovAddress.setTypeface(Typeface.MONOSPACE);
        ovAddress.setPadding(0, 0, 0, Ui.dp(this, 10));
        status.addView(ovAddress);
        status.addView(Ui.divider(this));

        LinearLayout stats = Ui.row(this);
        ovTps = stat(stats, "TPS", "\u2014");
        ovRam = stat(stats, "Engine RAM", "\u2014");
        ovCpu = stat(stats, "CPU", "\u2014");
        status.addView(stats);

        ovMemory = Ui.text(this, "", Ui.LABEL, Ui.MUTED, false);
        ovMemory.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        status.addView(ovMemory);
        ovBar = new Ui.Bar(this);
        status.addView(ovBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 4)));
        ovFree = Ui.text(this, "", Ui.LABEL, Ui.MUTED, false);
        ovFree.setPadding(0, Ui.dp(this, 6), 0, 0);
        status.addView(ovFree);

        ovUptime = Ui.text(this, "", Ui.LABEL, Ui.MUTED, false);
        ovUptime.setPadding(0, Ui.dp(this, 10), 0, 0);
        status.addView(ovUptime);
        ovIdle = Ui.text(this, "", Ui.LABEL, Ui.WARN, false);
        ovIdle.setPadding(0, Ui.dp(this, 6), 0, 0);
        ovIdle.setVisibility(View.GONE);
        status.addView(ovIdle);

        ovPrimary = Ui.primary(this, "Start server", () -> {
            if (lastStatus != null && (lastStatus.up()
                    || lastStatus.state == Status.State.STARTING)) {
                ServerService.stop(this, slug);
            } else {
                ServerService.start(this, slug);
            }
        });
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        big.topMargin = Ui.dp(this, Ui.GAP);
        status.addView(ovPrimary, big);

        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 8), 0, 0);
        ovRestart = Ui.secondary(this, "Restart", () -> {
            ServerService.restart(this, slug);
            toast("Restarting");
        });
        // Back up lives in the Backups tab; the two content pages are what people reach for here.
        Button files = Ui.secondary(this, "Files", () -> selectTab(4));
        Button mods = Ui.secondary(this, "Mods", () -> selectTab(5));
        row.addView(ovRestart, weight(6));
        row.addView(files, weight(6));
        row.addView(mods, weight(6));
        status.addView(row);
        column.addView(status);

        LinearLayout about = Ui.card(this);
        about.addView(Ui.section(this, "Paused or stopped?"));
        about.addView(Ui.text(this, "Paused means the engine is still running with nobody online; "
                + "it uses little CPU and answers instantly when someone joins. Stopped means the "
                + "process is gone, and the world is only on disk. The idle stop in Config can turn "
                + "Paused into Offline after the minutes you choose.", Ui.SMALL, Ui.MUTED, false));
        column.addView(about);
        return wrap(scroll);
    }

    private TextView stat(LinearLayout parent, String label, String value) {
        LinearLayout cell = Ui.column(this);
        TextView v = Ui.text(this, value, Ui.H2, Ui.TEXT, true);
        TextView l = Ui.text(this, label.toUpperCase(), Ui.SECTION, Ui.MUTED, true);
        l.setLetterSpacing(0.08f);
        cell.addView(v);
        cell.addView(l);
        parent.addView(cell, weight(6));
        return v;
    }

    private LinearLayout.LayoutParams weight(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = Ui.dp(this, margin);
        return lp;
    }

    private LinearLayout wrap(ScrollView scroll) {
        LinearLayout holder = Ui.column(this);
        holder.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return holder;
    }

    private void applyStatus(Status s) {
        lastStatus = s;
        if (title != null && ROUTE_SERVER.equals(route)) {
            // The heading is the server's name; the subtitle tells the state.
            if (topBar.getChildCount() > 1) {
                TextView sub = (TextView) ((LinearLayout) topBar.getChildAt(1)).getChildAt(1);
                sub.setText(s.state.label + (s.detail.isEmpty() ? "" : "  \u00b7  " + s.detail));
                sub.setTextColor(s.colour());
            }
        }
        if (ROUTE_CONFIG.equals(route)) {
            boolean running = s.up() || s.state == Status.State.STARTING
                    || s.state == Status.State.STOPPING;
            // Never rebuild the config screen on a poll: replacing the ScrollView under a finger
            // is how it became unclickable and jumped back to the top. Only the state-derived
            // bits change here.
            if (configForm != null && configForm.running != running) configForm.setRunning(running);
            return;
        }
        if (overviewBox == null || !ROUTE_SERVER.equals(route)) return;
        ovState.setText(s.state.label);
        ovState.setTextColor(s.colour());
        ovDot.setBackground(Ui.rounded(this, s.colour(), 6));
        String detail = s.detail;
        if (s.state == Status.State.PAUSED) {
            detail = "Nobody online: the engine is paused, still up and ready for a join.";
        } else if (s.state == Status.State.ONLINE && detail.isEmpty()) {
            detail = "Serving players";
        }
        ovDetail.setText(detail);
        ovAddress.setText(lanAddress() + ":" + s.port);
        ovPlayers.setText(s.players < 0 ? "" : s.players + (s.maxPlayers > 0
                ? " / " + s.maxPlayers + " players" : " players"));
        ovTps.setText(Double.isNaN(s.tps) ? "\u2014" : String.format("%.1f", s.tps));
        ovRam.setText(s.rss > 0 ? Memory.size(s.rss) : "\u2014");
        ovCpu.setText(Double.isNaN(s.cpu) ? "\u2014" : String.format("%.0f%%", s.cpu));
        boolean running = s.up() || s.state == Status.State.STARTING
                || s.state == Status.State.STOPPING;
        ovPrimary.setText(running ? "Stop server" : "Start server");
        boolean installing = s.state == Status.State.INSTALLING;
        ovPrimary.setEnabled(!installing);
        ovPrimary.setAlpha(installing ? 0.5f : 1f);
        ovRestart.setEnabled(s.up());
        ovRestart.setAlpha(s.up() ? 1f : 0.5f);
        if (s.memoryLimitMb > 0) {
            float ratio = s.rss <= 0 ? 0 : s.rss / (s.memoryLimitMb * 1048576f);
            ovBar.setVisibility(View.VISIBLE);
            ovBar.set(ratio, ratio > 0.9f ? Ui.BAD : Ui.ACCENT);
            ovMemory.setText("RAM " + (s.rss <= 0 ? "\u2014" : Memory.size(s.rss))
                    + " of " + Memory.mbLabel(s.memoryLimitMb) + " budget");
        } else {
            ovBar.setVisibility(View.GONE);
            ovMemory.setText(s.rss > 0 ? "RAM " + Memory.size(s.rss) : "");
        }
        ovFree.setText("Device: " + Memory.size(Memory.total(this)) + " total \u00b7 "
                + Memory.size(Memory.available(this)) + " free for Android now");
        StringBuilder under = new StringBuilder();
        if (s.uptimeSeconds > 0 && running) under.append("Up ").append(Status.duration(s.uptimeSeconds));
        if (s.chunks >= 0) {
            if (under.length() > 0) under.append("  \u00b7  ");
            under.append(s.chunks).append(" chunks");
        }
        if (!Double.isNaN(s.msptAvg)) {
            if (under.length() > 0) under.append("  \u00b7  ");
            under.append(String.format("%.1f", s.msptAvg)).append(" ms/tick");
        }
        ovUptime.setText(under);
        String idle = s.idleCountdown();
        ovIdle.setVisibility(idle.isEmpty() ? View.GONE : View.VISIBLE);
        ovIdle.setText(idle.isEmpty() ? "" : "Idle stop armed: " + idle);
        if (tab == 2 && metricsPage != null) metricsPage.setStatus(s);
    }

    // ---- console ------------------------------------------------------

    private LinearLayout buildConsole() {
        LinearLayout column = Ui.column(this);
        column.setPadding(Ui.dp(this, Ui.MARGIN), 0, Ui.dp(this, Ui.MARGIN), Ui.dp(this, 10));

        FrameLayout listBox = new FrameLayout(this);
        consoleLines.clear();
        consoleAdapter = new Lines(this, consoleLines);
        consoleList = new ListView(this);
        consoleList.setAdapter(consoleAdapter);
        consoleList.setBackground(Ui.rounded(this, Ui.SURFACE, 14));
        consoleList.setDivider(null);
        consoleList.setDividerHeight(0);
        consoleList.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        consoleList.setStackFromBottom(false);
        consoleList.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        consoleList.setClipToPadding(false);
        consoleList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                boolean atBottom = total == 0 || first + visible >= total - 1;
                if (atBottom != autoScroll) {
                    autoScroll = atBottom;
                    if (latestButton != null) {
                        latestButton.setVisibility(atBottom ? View.GONE : View.VISIBLE);
                    }
                }
            }
        });
        listBox.addView(consoleList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        consoleEmpty = Ui.text(this, "No output yet. Start the server, or type a command below.",
                Ui.SMALL, Ui.MUTED, false);
        consoleEmpty.setGravity(Gravity.CENTER);
        int emptyPad = Ui.dp(this, 24);
        consoleEmpty.setPadding(emptyPad, emptyPad, emptyPad, emptyPad);
        listBox.addView(consoleEmpty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        latestButton = Ui.chip(this, "Latest \u2193", () -> {
            autoScroll = true;
            latestButton.setVisibility(View.GONE);
            if (consoleAdapter != null) consoleList.setSelection(consoleAdapter.getCount() - 1);
        });
        latestButton.setBackground(Ui.rounded(this, Ui.SURFACE2, 20));
        latestButton.setVisibility(View.GONE);
        FrameLayout.LayoutParams latestLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        latestLp.setMargins(0, 0, Ui.dp(this, 12), Ui.dp(this, 12));
        listBox.addView(latestButton, latestLp);
        column.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        consoleChips = Ui.row(this);
        consoleChips.setPadding(0, Ui.dp(this, 8), 0, 0);
        scroll.addView(consoleChips);
        column.addView(scroll);
        buildChips();

        LinearLayout input = Ui.row(this);
        input.setPadding(0, Ui.dp(this, 8), 0, 0);
        consoleInput = Ui.field(this, "Command, like list or say hi", "");
        consoleInput.setSingleLine(true);
        consoleInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        consoleInput.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) {
                sendCommand(consoleInput.getText().toString());
                consoleInput.setText("");
                return true;
            }
            return false;
        });
        consoleInput.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                recall(-1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                recall(1);
                return true;
            }
            return false;
        });
        input.addView(consoleInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button send = Ui.primary(this, "Send", () -> {
            String text = consoleInput.getText().toString();
            consoleInput.setText("");
            sendCommand(text);
        });
        send.setContentDescription("Send the command");
        send.setOnLongClickListener(v -> {
            recall(-1);
            return true;
        });
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sendLp.leftMargin = Ui.dp(this, 8);
        input.addView(send, sendLp);
        column.addView(input);

        consoleSink = line -> {
            synchronized (pendingLines) {
                pendingLines.add(line);
            }
            if (!consoleFlushPosted) {
                consoleFlushPosted = true;
                main.postDelayed(this::flushConsole, 90);
            }
        };
        Log.listen(slug, consoleSink);
        final String loading = slug;
        new Thread(() -> {
            Log.load(MainActivity.this, loading, 800);
            List<String> start = Log.snapshot(loading, 800);
            main.post(() -> {
                if (consoleAdapter == null || !loading.equals(slug)) return;
                consoleLines.clear();
                consoleLines.addAll(start);
                consoleAdapter.notifyDataSetChanged();
                if (consoleEmpty != null) {
                    consoleEmpty.setVisibility(start.isEmpty() ? View.VISIBLE : View.GONE);
                }
                if (!start.isEmpty()) {
                    consoleList.setSelection(consoleAdapter.getCount() - 1);
                }
            });
        }, "console-load").start();
        historyCursor = history().size();
        return column;
    }

    private void flushConsole() {
        consoleFlushPosted = false;
        List<String> batch;
        synchronized (pendingLines) {
            if (pendingLines.isEmpty()) return;
            batch = new ArrayList<>(pendingLines);
            pendingLines.clear();
        }
        if (consoleAdapter == null) return;
        consoleLines.addAll(batch);
        while (consoleLines.size() > 1500) consoleLines.remove(0);
        consoleAdapter.notifyDataSetChanged();
        if (consoleEmpty != null) consoleEmpty.setVisibility(View.GONE);
        if (autoScroll) {
            consoleList.setSelection(consoleAdapter.getCount() - 1);
            if (latestButton != null) latestButton.setVisibility(View.GONE);
        } else if (latestButton != null) {
            latestButton.setVisibility(View.VISIBLE);
        }
    }

    private void unregisterConsole() {
        if (consoleSink != null) {
            Log.forget(consoleSink);
            consoleSink = null;
        }
        consoleAdapter = null;
        consoleList = null;
        consoleEmpty = null;
        latestButton = null;
        synchronized (pendingLines) {
            pendingLines.clear();
        }
        consoleFlushPosted = false;
    }

    private void sendCommand(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) return;
        Status s = lastStatus;
        if (s == null || !s.acceptsCommands()) {
            String why = s == null ? "The server state is unknown." : "The server is " + s.state.label
                    + ". Start it from Overview first.";
            Log.add(slug, "!! " + why);
            toast(why);
            return;
        }
        remember(text);
        autoScroll = true;
        if (latestButton != null) latestButton.setVisibility(View.GONE);
        final String target = slug;
        final String command = text;
        new Thread(() -> {
            try {
                Commands.send(this, target, command);
            } catch (Exception e) {
                Log.add(target, "!! " + e.getMessage());
            }
        }, "console-cmd").start();
    }

    private void recall(int direction) {
        if (consoleInput == null) return;
        List<String> all = history();
        if (all.isEmpty()) return;
        historyCursor = Math.max(0, Math.min(all.size(), historyCursor + direction));
        if (historyCursor < 0) historyCursor = 0;
        if (historyCursor >= all.size()) {
            consoleInput.setText("");
            historyCursor = all.size();
            return;
        }
        consoleInput.setText(all.get(historyCursor));
        consoleInput.setSelection(consoleInput.getText().length());
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private List<String> history() {
        List<String> out = new ArrayList<>();
        String stored = prefs().getString("history." + slug, "");
        for (String line : stored.split("\n")) {
            if (!line.trim().isEmpty()) out.add(line);
        }
        return out;
    }

    private void remember(String command) {
        List<String> all = history();
        all.remove(command);
        all.add(0, command);
        while (all.size() > 12) all.remove(all.size() - 1);
        prefs().edit().putString("history." + slug, String.join("\n", all)).apply();
        historyCursor = all.size();
        buildChips();
    }

    private void buildChips() {
        if (consoleChips == null) return;
        consoleChips.removeAllViews();
        TextView previous = Ui.chip(this, "\u2191", () -> recall(-1));
        previous.setContentDescription("Previous command");
        TextView next = Ui.chip(this, "\u2193", () -> recall(1));
        next.setContentDescription("Next command");
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arrowLp.rightMargin = Ui.dp(this, 8);
        consoleChips.addView(previous, arrowLp);
        LinearLayout.LayoutParams arrowLp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arrowLp2.rightMargin = Ui.dp(this, 12);
        consoleChips.addView(next, arrowLp2);
        List<String> all = history();
        if (all.isEmpty()) {
            all = Arrays.asList("list", "say Hello", "save-all", "whitelist on");
        }
        for (String command : all.subList(0, Math.min(all.size(), 8))) {
            TextView chip = Ui.chip(this, command, () -> {
                consoleInput.setText(command);
                consoleInput.setSelection(command.length());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            consoleChips.addView(chip, lp);
        }
    }

    /** Monospace, selectable lines; one row per line, so 50 lines a second stay cheap. */
    private static final class Lines extends BaseAdapter {
        private final Context context;
        private final ArrayList<String> lines;

        Lines(Context context, ArrayList<String> lines) {
            this.context = context;
            this.lines = lines;
        }

        @Override
        public int getCount() {
            return lines.size();
        }

        @Override
        public Object getItem(int position) {
            return lines.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView view = convertView instanceof TextView ? (TextView) convertView
                    : new TextView(context);
            String line = lines.get(position);
            view.setText(line);
            view.setTypeface(Typeface.MONOSPACE);
            view.setTextSize(12);
            view.setTextIsSelectable(true);
            int colour = Ui.TEXT;
            String upper = line.toUpperCase();
            if (line.startsWith("!!") || upper.contains("[ERROR]") || upper.contains("/ERROR]")) {
                colour = Ui.BAD;
            } else if (upper.contains("[WARN]") || upper.contains("/WARN]")) {
                colour = Ui.WARN;
            } else if (line.startsWith(">")) {
                colour = Ui.ACCENT;
            } else if (line.startsWith("--")) {
                colour = Ui.MUTED;
            }
            view.setTextColor(colour);
            view.setPadding(0, Ui.dp(context, 2), 0, Ui.dp(context, 2));
            return view;
        }
    }

    // ---- config -------------------------------------------------------

    private void openConfig(String name, String returnTo) {
        slug = name;
        configReturn = returnTo;
        showConfig(returnTo);
    }

    private void leaveConfig() {
        if (configDirty) {
            new AlertDialog.Builder(this)
                    .setTitle("Discard changes?")
                    .setMessage("The settings you changed have not been saved.")
                    .setNegativeButton("Keep editing", null)
                    .setPositiveButton("Discard", (d, w) -> {
                        configDirty = false;
                        leaveConfigNow();
                    })
                    .show();
        } else {
            leaveConfigNow();
        }
    }

    private void leaveConfigNow() {
        configDirty = false;
        if (ROUTE_LIST.equals(configReturn) || slug == null) showList();
        else showServer();
    }

    private void showConfig(String returnTo) {
        if (slug == null || !Servers.exists(this, slug)) {
            showList();
            return;
        }
        configReturn = returnTo;
        route = ROUTE_CONFIG;
        configDirty = false;
        Status known = cards.containsKey(slug) && cards.get(slug).status != null
                ? cards.get(slug).status : lastStatus;
        if (known != null && known.slug.equals(slug)) {
            lastStatus = known;
        } else if (lastStatus != null && !lastStatus.slug.equals(slug)) {
            lastStatus = null;
        }
        setTop("Config", Servers.displayName(this, slug), true);
        installTopBar();
        body.removeAllViews();
        nav.setVisibility(View.GONE);
        unregisterConsole();
        applyInsets();

        ScrollView scroll = new ScrollView(this);
        LinearLayout column = Ui.column(this);
        column.setPadding(Ui.dp(this, Ui.MARGIN), Ui.dp(this, 4),
                Ui.dp(this, Ui.MARGIN), Ui.dp(this, Ui.MARGIN));
        scroll.addView(column);

        ConfigForm form = new ConfigForm(column);
        configForm = form;
        LinearLayout screen = Ui.column(this);
        screen.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        screen.addView(form.bar);
        body.addView(screen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pollNow();
    }

    private final class ConfigForm {
        final EditText worldName, seed, motd, port, idle;
        final Spinner mode, difficulty;
        final boolean[] hardcore = new boolean[1];
        final boolean[] online = new boolean[1];
        final boolean[] whitelist = new boolean[1];
        final boolean[] lowMemory = new boolean[1];
        final boolean[] requirePack = new boolean[1];
        Ui.NumberInput maxPlayers;
        Ui.Stepper viewDistance, simulation;
        final SeekBar memoryBar;
        final TextView memoryValue, memoryDetail, memoryWarn, error;
        final TextView lockedNote;
        final TextView packSummary;
        final Button save, deleteButton;
        final LinearLayout bar;
        boolean packLocal;
        String packUrl;
        int memoryMb;
        boolean running;

        ConfigForm(LinearLayout column) {
            String toml = Toml.read(new File(Bin.serverDir(MainActivity.this, slug), "server.toml"));
            if (toml.isEmpty()) {
                column.addView(Ui.empty(MainActivity.this, "This server has no server.toml",
                        "Create the server again from the list; its world folder is still on disk.",
                        null, null));
            }
            running = lastStatus != null && (lastStatus.up()
                    || lastStatus.state == Status.State.STARTING
                    || lastStatus.state == Status.State.STOPPING);

            column.addView(Ui.section(MainActivity.this, "World"));
            LinearLayout world = Ui.card(MainActivity.this);
            worldName = field(world, "World folder", Toml.get(toml, "world", "name"));
            seed = field(world, "Seed (empty: random)", Toml.get(toml, "world", "seed"));
            mode = spinner(world, "Game mode",
                    new String[]{"survival", "creative", "adventure", "spectator"},
                    Toml.get(toml, "world", "game_mode"));
            difficulty = spinner(world, "Difficulty",
                    new String[]{"peaceful", "easy", "normal", "hard"},
                    Toml.get(toml, "world", "difficulty"));
            hardcore[0] = Toml.getBool(toml, "world", "hardcore", false);
            world.addView(Ui.switchRow(MainActivity.this, "Hardcore", "One life, no respawn",
                    hardcore[0], v -> {
                        hardcore[0] = v;
                        dirty();
                    }));
            column.addView(world);

            column.addView(Ui.section(MainActivity.this, "Server"));
            LinearLayout server = Ui.card(MainActivity.this);
            motd = field(server, "MOTD", Toml.get(toml, "server", "motd"));
            port = field(server, "Port", String.valueOf(Toml.getInt(toml, "server", "port", 25565)));
            port.setInputType(InputType.TYPE_CLASS_NUMBER);
            maxPlayers = number(server, "Max players", "How many can be online at once, 1 to 100",
                    Toml.getInt(toml, "server", "max_players", 20), 1, 100);
            online[0] = Toml.getBool(toml, "server", "online_mode", false);
            server.addView(Ui.switchRow(MainActivity.this, "Online mode",
                    "Microsoft accounts are checked; off lets any name join", online[0], v -> {
                        online[0] = v;
                        dirty();
                    }));
            whitelist[0] = Toml.getBool(toml, "server", "whitelist", true);
            server.addView(Ui.switchRow(MainActivity.this, "Whitelist",
                    "Only listed players and operators may join", whitelist[0], v -> {
                        whitelist[0] = v;
                        dirty();
                    }));
            idle = field(server, "Idle stop (minutes)", String.valueOf(
                    Toml.getInt(toml, "server", "idle_stop_minutes", 0)));
            idle.setInputType(InputType.TYPE_CLASS_NUMBER);
            TextView idleNote = Ui.text(MainActivity.this,
                    "0 never stops. After this many minutes with nobody online (and nobody logging "
                            + "in), the server saves and stops. Vanilla's pause-when-empty-seconds "
                            + "only pauses; this turns Paused into Offline, and says why in the console.",
                    Ui.LABEL, Ui.MUTED, false);
            idleNote.setPadding(0, 0, 0, Ui.dp(MainActivity.this, 8));
            server.addView(idleNote);
            column.addView(server);

            column.addView(Ui.section(MainActivity.this, "Performance"));
            LinearLayout perf = Ui.card(MainActivity.this);
            viewDistance = stepper(perf, "View distance", "Chunks sent to each player",
                    Toml.getInt(toml, "server", "view_distance", 10), 2, 32, 1);
            simulation = stepper(perf, "Simulation distance", "Chunks that tick",
                    Toml.getInt(toml, "server", "simulation_distance", 10), 2, 32, 1);
            lowMemory[0] = Toml.getBool(toml, "engine", "low_memory", false);
            perf.addView(Ui.switchRow(MainActivity.this, "Low memory",
                    "No transparent huge pages: ~60 MB less idle, ~1% slower ticks",
                    lowMemory[0], v -> {
                        lowMemory[0] = v;
                        dirty();
                    }));

            int max = Memory.maxMb(MainActivity.this);
            int stored = Toml.getInt(toml, "engine", "memory_limit_mb", 0);
            memoryMb = Memory.clampMb(MainActivity.this,
                    stored <= 0 ? Memory.defaultMb(MainActivity.this) : stored);

            LinearLayout memoryHeader = Ui.row(MainActivity.this);
            memoryHeader.setPadding(0, Ui.dp(MainActivity.this, 10), 0, 0);
            memoryHeader.addView(Ui.text(MainActivity.this, "Memory budget", Ui.BODY, Ui.TEXT, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            memoryValue = Ui.text(MainActivity.this, Memory.mbLabel(memoryMb), Ui.TITLE,
                    Ui.TEXT, true);
            memoryHeader.addView(memoryValue);
            perf.addView(memoryHeader);

            memoryDetail = Ui.text(MainActivity.this, memorySummary(memoryMb), Ui.LABEL,
                    Ui.MUTED, false);
            memoryDetail.setPadding(0, Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 8));

            memoryBar = new SeekBar(MainActivity.this);
            int steps = Math.max(0, (max - Memory.MIN_MB) / Memory.STEP_MB);
            memoryBar.setMax(steps);
            memoryBar.setProgress(Math.round(
                    (memoryMb - Memory.MIN_MB) / (float) Memory.STEP_MB));
            memoryBar.setEnabled(!running);
            memoryBar.setAlpha(running ? 0.5f : 1f);
            memoryBar.setContentDescription("Memory budget in megabytes");
            memoryBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    memoryMb = Memory.MIN_MB + progress * Memory.STEP_MB;
                    memoryValue.setText(Memory.mbLabel(memoryMb));
                    memoryDetail.setText(memorySummary(memoryMb));
                    updateMemoryWarning();
                    if (fromUser) dirty();
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            perf.addView(memoryBar);
            memoryWarn = Ui.text(MainActivity.this, "", Ui.LABEL, Ui.WARN, false);
            memoryWarn.setPadding(0, Ui.dp(MainActivity.this, 4), 0, 0);
            memoryWarn.setVisibility(View.GONE);
            perf.addView(memoryWarn);
            perf.addView(memoryDetail);
            updateMemoryWarning();
            TextView memoryNote = Ui.text(MainActivity.this,
                    "Range " + Memory.mbLabel(Memory.MIN_MB) + " to " + Memory.mbLabel(max)
                            + ", in " + Memory.STEP_MB + " MB steps: all the memory the phone can "
                            + "give right now. It writes [engine] memory_limit_mb and the supervisor "
                            + "caps the engine's address space with setrlimit(RLIMIT_AS); the bar "
                            + "shows RSS, which is smaller. The engine stops with a clear error "
                            + "instead of starving the phone if it goes over. It needs about 900 MB "
                            + "of address space just to load.",
                    Ui.LABEL, Ui.MUTED, false);
            perf.addView(memoryNote);
            lockedNote = Ui.text(MainActivity.this,
                    "The server is running. Stop it to change the memory budget; the new value "
                            + "applies on the next start.", Ui.LABEL, Ui.WARN, false);
            lockedNote.setPadding(0, Ui.dp(MainActivity.this, 8), 0, 0);
            lockedNote.setVisibility(running ? View.VISIBLE : View.GONE);
            perf.addView(lockedNote);
            column.addView(perf);

            column.addView(Ui.section(MainActivity.this, "Content"));
            LinearLayout content = Ui.card(MainActivity.this);
            content.addView(Ui.text(MainActivity.this, "Texture pack (resource pack)",
                    Ui.BODY, Ui.TEXT, false));
            String existing = Toml.get(toml, "properties", "resource-pack");
            packLocal = Packs.local(MainActivity.this, slug);
            packUrl = packLocal ? "" : existing;
            requirePack[0] = Toml.getBool(toml, "properties", "require-resource-pack", false);
            packSummary = Ui.text(MainActivity.this, packLabel(), Ui.LABEL, Ui.MUTED, false);
            packSummary.setPadding(0, Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 8));
            content.addView(packSummary);

            LinearLayout packActions = Ui.row(MainActivity.this);
            Button choosePack = Ui.secondary(MainActivity.this, "Choose .zip", () -> choosePackFile());
            Button useUrl = Ui.secondary(MainActivity.this, "Use a URL", this::askPackUrl);
            Button removePack = Ui.secondary(MainActivity.this, "Remove", this::clearPack);
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            p1.rightMargin = Ui.dp(MainActivity.this, 6);
            packActions.addView(choosePack, p1);
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            p2.rightMargin = Ui.dp(MainActivity.this, 6);
            packActions.addView(useUrl, p2);
            packActions.addView(removePack, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            content.addView(packActions);

            content.addView(Ui.switchRow(MainActivity.this, "Required",
                    "Players must accept the pack to join", requirePack[0], v -> {
                        requirePack[0] = v;
                        dirty();
                    }));
            TextView packNote = Ui.text(MainActivity.this,
                    "A pack chosen here is copied into this server's resourcepacks folder and served "
                            + "to players over Wi-Fi when the server starts (the URL follows the "
                            + "phone's address; it needs a LAN, not mobile data). A URL is for a pack "
                            + "hosted somewhere else. Vanilla clients download it the first time they "
                            + "join.",
                    Ui.LABEL, Ui.MUTED, false);
            packNote.setPadding(0, Ui.dp(MainActivity.this, 6), 0, 0);
            content.addView(packNote);
            column.addView(content);

            column.addView(Ui.section(MainActivity.this, "Danger"));
            LinearLayout danger = Ui.card(MainActivity.this);
            danger.addView(Ui.text(MainActivity.this,
                    "Deleting removes this server's folder: world, logs and backups.", Ui.LABEL,
                    Ui.MUTED, false));
            Button delete = Ui.danger(MainActivity.this, "Delete this server", this::delete);
            deleteButton = delete;
            delete.setEnabled(!running);
            delete.setAlpha(running ? 0.5f : 1f);
            LinearLayout.LayoutParams deleteLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            deleteLp.topMargin = Ui.dp(MainActivity.this, 10);
            danger.addView(delete, deleteLp);
            column.addView(danger);

            error = Ui.text(MainActivity.this, "", Ui.LABEL, Ui.BAD, false);
            error.setPadding(Ui.dp(MainActivity.this, 2), Ui.dp(MainActivity.this, 4),
                    Ui.dp(MainActivity.this, 2), Ui.dp(MainActivity.this, 8));
            error.setVisibility(View.GONE);

            bar = Ui.column(MainActivity.this);
            bar.setBackgroundColor(Ui.SURFACE);
            bar.setPadding(Ui.dp(MainActivity.this, Ui.MARGIN), Ui.dp(MainActivity.this, 8),
                    Ui.dp(MainActivity.this, Ui.MARGIN), Ui.dp(MainActivity.this, 8));
            bar.addView(error);
            save = Ui.primary(MainActivity.this, "Save", this::save);
            save.setContentDescription("Save the settings");
            bar.addView(save, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            watch(worldName);
            watch(seed);
            watch(motd);
            watch(port);
            watch(idle);
            main.postDelayed(() -> {
                final int[] modeAt = {mode.getSelectedItemPosition()};
                final int[] difficultyAt = {difficulty.getSelectedItemPosition()};
                mode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int position,
                                               long id) {
                        if (position != modeAt[0]) {
                            modeAt[0] = position;
                            dirty();
                        }
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                });
                difficulty.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int position,
                                               long id) {
                        if (position != difficultyAt[0]) {
                            difficultyAt[0] = position;
                            dirty();
                        }
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                });
            }, 250);
        }

        private String memorySummary(int mb) {
            Status s = lastStatus;
            long rss = s == null ? 0 : s.rss;
            long left = Memory.leftover(MainActivity.this, mb);
            return "Device " + Memory.size(Memory.total(MainActivity.this)) + " total  \u00b7  "
                    + Memory.size(Memory.available(MainActivity.this)) + " free now  \u00b7  "
                    + "left for Android " + Memory.size(Math.max(0, left)) + "  \u00b7  "
                    + "engine now " + (rss > 0 ? Memory.size(rss) : "\u2014");
        }

        /** The warning is a fact, not a block: Save asks once, then does what was asked. */
        private void updateMemoryWarning() {
            if (memoryWarn == null) return;
            long left = Memory.leftover(MainActivity.this, memoryMb);
            if (left < (long) Memory.WARN_LEFT_MB * 1024 * 1024) {
                memoryWarn.setText("Only " + Memory.size(Math.max(0, left))
                        + " would be left for Android; the phone may kill the server, or the "
                        + "engine may fail to start. Saving asks first.");
                memoryWarn.setVisibility(View.VISIBLE);
            } else {
                memoryWarn.setVisibility(View.GONE);
            }
        }

        /** The same screen, with the running/stopped bits turned on or off: never rebuilt. */
        void setRunning(boolean now) {
            running = now;
            memoryBar.setEnabled(!now);
            memoryBar.setAlpha(now ? 0.5f : 1f);
            maxPlayers.setEnabled(!now);
            deleteButton.setEnabled(!now);
            deleteButton.setAlpha(now ? 0.5f : 1f);
            lockedNote.setVisibility(now ? View.VISIBLE : View.GONE);
        }

        private EditText field(LinearLayout parent, String label, String value) {
            LinearLayout row = Ui.settingRow(MainActivity.this, label, null);
            EditText edit = Ui.field(MainActivity.this, label, value);
            row.addView(edit, new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 170),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            parent.addView(row);
            return edit;
        }

        private Spinner spinner(LinearLayout parent, String label, String[] values, String current) {
            LinearLayout row = Ui.settingRow(MainActivity.this, label, null);
            Spinner spinner = new Spinner(MainActivity.this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(MainActivity.this,
                    android.R.layout.simple_spinner_item, values);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinner.setAdapter(adapter);
            for (int i = 0; i < values.length; i++) {
                if (values[i].equalsIgnoreCase(current)) spinner.setSelection(i);
            }
            spinner.setContentDescription(label);
            row.addView(spinner);
            parent.addView(row);
            return spinner;
        }

        private Ui.Stepper stepper(LinearLayout parent, String label, String sub, int value,
                                   int min, int max, int step) {
            LinearLayout row = Ui.settingRow(MainActivity.this, label, sub);
            Ui.Stepper stepper = new Ui.Stepper(MainActivity.this, value, min, max, step,
                    v -> dirty());
            row.addView(stepper.view);
            parent.addView(row);
            return stepper;
        }

        private Ui.NumberInput number(LinearLayout parent, String label, String sub, int value,
                                      int min, int max) {
            LinearLayout row = Ui.settingRow(MainActivity.this, label, sub);
            Ui.NumberInput input = new Ui.NumberInput(MainActivity.this, value, min, max,
                    v -> dirty());
            row.addView(input.view);
            parent.addView(row);
            return input;
        }

        // ---- resource pack -------------------------------------------------

        private String packLabel() {
            if (packLocal) {
                File pack = Packs.file(MainActivity.this, slug);
                String url = Packs.url(slug);
                return "From this phone: " + Memory.size(pack.length()) + "  \u00b7  "
                        + (url == null
                        ? "no LAN address right now, so players cannot download it"
                        : url);
            }
            if (packUrl != null && !packUrl.trim().isEmpty()) {
                return "From a URL: " + packUrl.trim();
            }
            return "No pack. Players see the vanilla textures.";
        }

        /** Called when the picked zip has been copied in. */
        void setPackFile() {
            packLocal = true;
            packUrl = "";
            packSummary.setText(packLabel());
            dirty();
        }

        void packFailed(String why) {
            error.setText(why);
            error.setTextColor(Ui.BAD);
            error.setVisibility(View.VISIBLE);
        }

        private void askPackUrl() {
            EditText url = Ui.field(MainActivity.this, "https://example.com/pack.zip",
                    packUrl == null ? "" : packUrl);
            url.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
            int pad = Ui.dp(MainActivity.this, Ui.MARGIN);
            LinearLayout box = Ui.column(MainActivity.this);
            box.setPadding(pad, pad, pad, pad);
            box.addView(Ui.text(MainActivity.this,
                    "A direct link to a .zip that a browser would download. The phone does not host "
                            + "it, so it must stay online for players to fetch it.",
                    Ui.LABEL, Ui.MUTED, false));
            box.addView(url);
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Resource pack URL")
                    .setView(box)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Use", (d, w) -> {
                        packUrl = url.getText().toString().trim();
                        packLocal = false;
                        packSummary.setText(packLabel());
                        dirty();
                    })
                    .show();
        }

        private void clearPack() {
            packLocal = false;
            packUrl = "";
            //noinspection ResultOfMethodCallIgnored
            Packs.file(MainActivity.this, slug).delete();
            packSummary.setText(packLabel());
            dirty();
        }

        private void choosePackFile() {
            startPackPicker();
        }

        private void watch(EditText edit) {
            edit.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    dirty();
                }
            });
        }

        private void dirty() {
            configDirty = true;
            if (error != null) error.setVisibility(View.GONE);
        }

        private void save() {
            String problem = validate();
            if (problem != null) {
                error.setText(problem);
                error.setTextColor(Ui.BAD);
                error.setVisibility(View.VISIBLE);
                return;
            }
            long left = Memory.leftover(MainActivity.this, memoryMb);
            if (left < (long) Memory.WARN_LEFT_MB * 1024 * 1024) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Leave so little for Android?")
                        .setMessage("The server would take " + Memory.mbLabel(memoryMb)
                                + ", leaving " + Memory.size(Math.max(0, left))
                                + " for Android itself. The phone may kill the server, or the "
                                + "engine may fail to start. Save anyway?")
                        .setNegativeButton("Adjust", null)
                        .setPositiveButton("Save anyway", (d, w) -> saveNow())
                        .show();
                return;
            }
            saveNow();
        }

        private void saveNow() {
            try {
                org.json.JSONObject cfg = new org.json.JSONObject();
                cfg.put("worldName", worldName.getText().toString().trim());
                cfg.put("seed", seed.getText().toString().trim());
                cfg.put("mode", mode.getSelectedItem().toString());
                cfg.put("difficulty", difficulty.getSelectedItem().toString());
                cfg.put("hardcore", hardcore[0]);
                cfg.put("motd", motd.getText().toString().trim());
                cfg.put("port", Integer.parseInt(port.getText().toString().trim()));
                cfg.put("maxPlayers", maxPlayers.value());
                cfg.put("onlineMode", online[0]);
                cfg.put("whitelist", whitelist[0]);
                cfg.put("viewDistance", viewDistance.value());
                cfg.put("simulationDistance", simulation.value());
                cfg.put("idleStopMinutes", Integer.parseInt(idle.getText().toString().trim()));
                cfg.put("lowMemory", lowMemory[0]);
                cfg.put("memoryMb", memoryMb);
                cfg.put("packLocal", packLocal);
                cfg.put("packUrl", packUrl);
                cfg.put("requirePack", requirePack[0]);
                ConfigWriter.save(MainActivity.this, slug, cfg);
                configDirty = false;
                if (running) {
                    error.setText("Saved. Restart to apply.");
                    error.setTextColor(Ui.WARN);
                    error.setVisibility(View.VISIBLE);
                    toast("Saved. Restart to apply.");
                } else {
                    error.setText("Saved.");
                    error.setTextColor(Ui.OK);
                    error.setVisibility(View.VISIBLE);
                    toast("Saved");
                }
            } catch (Exception e) {
                error.setText("Could not save: " + e.getMessage());
                error.setTextColor(Ui.BAD);
                error.setVisibility(View.VISIBLE);
            }
        }

        private String validate() {
            String name = worldName.getText().toString().trim();
            if (name.isEmpty()) return "World folder: use a folder name, like world.";
            if (name.contains("/") || name.contains("\\") || name.equals("..")) {
                return "World folder: a name cannot contain slashes or be '..'.";
            }
            int portNumber;
            try {
                portNumber = Integer.parseInt(port.getText().toString().trim());
            } catch (Exception e) {
                return "Port: use a number from 1 to 65535.";
            }
            if (portNumber < 1 || portNumber > 65535) return "Port: use a number from 1 to 65535.";
            for (String other : Servers.slugs(MainActivity.this)) {
                if (other.equals(slug)) continue;
                if (Servers.serverPort(MainActivity.this, other) == portNumber) {
                    return "Port " + portNumber + " is already used by "
                            + Servers.displayName(MainActivity.this, other) + ".";
                }
            }
            int idleNumber;
            try {
                idleNumber = Integer.parseInt(idle.getText().toString().trim());
            } catch (Exception e) {
                return "Idle stop: use minutes, 0 to 10080 (0 never stops).";
            }
            if (idleNumber < 0 || idleNumber > 10080) {
                return "Idle stop: use minutes, 0 to 10080 (0 never stops).";
            }
            int max = Memory.maxMb(MainActivity.this);
            if (memoryMb < Memory.MIN_MB || memoryMb > max) {
                return "Memory: use " + Memory.MIN_MB + " MB to " + max + " MB on this device.";
            }
            if (!maxPlayers.valid()) return "Max players: type a whole number from 1 to 100.";
            if (packLocal && !Packs.file(MainActivity.this, slug).isFile()) {
                return "Texture pack: the file is gone. Choose it again, or remove the pack.";
            }
            if (packLocal && Packs.url(slug) == null) {
                return "Texture pack: this phone has no LAN address right now. Join Wi-Fi so players "
                        + "can download it, or use a URL instead.";
            }
            return null;
        }

        private void delete() {
            if (running || ServerService.starting(slug) || ServerService.processAlive(slug)) {
                toast("Stop the server before deleting it");
                return;
            }
            String name = Servers.displayName(MainActivity.this, slug);
            final String target = slug;
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Delete " + name + "?")
                    .setMessage("Its folder, world, logs and backups are deleted. This cannot be undone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (d, w) -> {
                        configDirty = false;
                        toast("Deleting " + name + "\u2026");
                        new Thread(() -> {
                            File dir = Bin.serverDir(MainActivity.this, target);
                            if (Api.status(dir) != null || EngineControl.running(dir)) {
                                toast("The server is running: stop it first");
                                return;
                            }
                            Servers.delete(MainActivity.this, target);
                            toast(name + " deleted");
                            runOnUiThread(MainActivity.this::showList);
                        }, "delete-server").start();
                    })
                    .show();
        }
    }

    // ---- picked files ---------------------------------------------------

    private static final int REQ_PACK = 41;
    private static final int REQ_IMPORT = 42;
    /** Read by ModsPage, which asks for its own file. */
    static final int REQ_MOD = 43;
    private String packSlug;

    private void startPackPicker() {
        packSlug = slug;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_PACK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        if (request == REQ_PACK && packSlug != null) {
            final String target = packSlug;
            toast("Copying the pack\u2026");
            new Thread(() -> {
                String problem = null;
                try {
                    File dir = Packs.dir(this, target);
                    Imports.copy(this, uri, dir, Packs.NAME);
                } catch (Exception e) {
                    problem = "Could not copy the pack: " + e.getMessage();
                    Log.add(target, "!! " + problem);
                }
                final String why = problem;
                main.post(() -> {
                    if (why != null) {
                        toast(why);
                        if (configForm != null) configForm.packFailed(why);
                        return;
                    }
                    toast("Pack added; save to use it");
                    if (configForm != null) configForm.setPackFile();
                });
            }, "pack-copy").start();
        } else if (request == REQ_IMPORT && filesPage != null) {
            filesPage.importPicked(uri);
        } else if (request == REQ_MOD && modsPage != null) {
            modsPage.importPicked(uri);
        }
    }

    // ---- create a server ----------------------------------------------
    private void newServerDialog() {
        if (Setup.downloading()) {
            toast("The game files are still downloading");
            return;
        }
        if (!Setup.installed(this)) {
            toast("Download the game files first");
            return;
        }
        LinearLayout form = Ui.column(this);
        int p = Ui.dp(this, Ui.MARGIN);
        form.setPadding(p, p, p, p);
        form.setBackgroundColor(Ui.BG);

        EditText name = Ui.field(this, "Server name", "");
        TextView folder = Ui.text(this, "Folder: " + Servers.slugify(""), Ui.LABEL, Ui.MUTED, false);
        folder.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), 0, Ui.dp(this, 8));
        name.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                folder.setText("Folder: " + Servers.unique(MainActivity.this, s.toString()));
            }
        });
        form.addView(name, matchWrap());
        form.addView(folder);

        EditText port = Ui.field(this, "Port", String.valueOf(Servers.suggestedPort(this)));
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(port, matchWrap());
        EditText world = Ui.field(this, "World", "world");
        form.addView(world, matchWrap());

        TextView memoryValue = Ui.text(this, Memory.mbLabel(Memory.defaultMb(this)), Ui.TITLE,
                Ui.TEXT, true);
        memoryValue.setPadding(0, Ui.dp(this, 10), 0, 0);
        form.addView(memoryValue);
        LinearLayout memoryRow = Ui.row(this);
        memoryRow.addView(Ui.text(this, "Memory budget", Ui.SMALL, Ui.MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        SeekBar memory = new SeekBar(this);
        int max = Memory.maxMb(this);
        memory.setMax(Math.max(0, (max - Memory.MIN_MB) / Memory.STEP_MB));
        int initial = Memory.defaultMb(this);
        int[] chosen = {initial};
        memory.setProgress(Math.round((initial - Memory.MIN_MB) / (float) Memory.STEP_MB));
        memory.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                chosen[0] = Memory.MIN_MB + progress * Memory.STEP_MB;
                memoryValue.setText(Memory.mbLabel(chosen[0]));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        memoryRow.addView(memory, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        form.addView(memoryRow);
        TextView hint = Ui.text(this, "The slider reads this phone: up to " + Memory.mbLabel(max)
                + ", all the memory Android can give right now. Below 500 MB left the config screen "
                + "warns; the engine needs about 900 MB just to load.", Ui.LABEL, Ui.MUTED, false);
        form.addView(hint);

        TextView error = Ui.text(this, "", Ui.LABEL, Ui.BAD, false);
        error.setVisibility(View.GONE);
        form.addView(error);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("New server")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String serverName = name.getText().toString().trim();
                    if (serverName.isEmpty()) {
                        showFormError(error, "Give the server a name");
                        return;
                    }
                    int portNumber;
                    try {
                        portNumber = Integer.parseInt(port.getText().toString().trim());
                    } catch (Exception e) {
                        showFormError(error, "Port: use a number from 1 to 65535");
                        return;
                    }
                    if (portNumber < 1 || portNumber > 65535) {
                        showFormError(error, "Port: use a number from 1 to 65535");
                        return;
                    }
                    if (Servers.portUsed(this, portNumber, null)) {
                        showFormError(error, "Port " + portNumber + " is already used by another server");
                        return;
                    }
                    String worldName = world.getText().toString().trim();
                    if (worldName.isEmpty()) worldName = "world";
                    if (worldName.contains("/") || worldName.contains("\\")
                            || worldName.equals("..")) {
                        showFormError(error, "World: a name cannot contain slashes");
                        return;
                    }
                    int panelPort = Servers.suggestedPanelPort(this);
                    int memoryMb = Memory.clampMb(this, chosen[0]);
                    final String fWorld = worldName;
                    final int fPort = portNumber;
                    final int fPanel = panelPort;
                    final int fMemory = memoryMb;
                    dialog.dismiss();
                    toast("Creating " + serverName);
                    new Thread(() -> {
                        try {
                            Setup.createServer(this, serverName, fPort, fPanel, fWorld, fMemory);
                            toast(serverName + " created");
                            runOnUiThread(this::showList);
                        } catch (Exception e) {
                            Log.add(Servers.slugify(serverName), "!! could not create the server: " + e);
                            toast("Could not create the server: " + e.getMessage());
                        }
                    }, "create-server").start();
                }));
        dialog.show();
    }

    private void showFormError(TextView error, String text) {
        error.setText(text);
        error.setVisibility(View.VISIBLE);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ---- polling ------------------------------------------------------

    private void startPolling() {
        if (poll == null || pollFuture != null) return;
        pollFuture = poll.scheduleWithFixedDelay(this::pollOnce, 0, 1500, TimeUnit.MILLISECONDS);
    }

    private void stopPolling() {
        if (pollFuture != null) {
            pollFuture.cancel(false);
            pollFuture = null;
        }
    }

    private void pollNow() {
        if (poll == null || poll.isShutdown()) return;
        try {
            poll.execute(this::pollOnce);
        } catch (Exception ignored) {
            // The activity is going away.
        }
    }

    private void pollOnce() {
        String current = route;
        String currentSlug = slug;
        if (ROUTE_LIST.equals(current)) {
            List<String> slugs = Servers.slugs(this);
            Map<String, Status> out = new LinkedHashMap<>();
            for (String name : slugs) out.put(name, Status.read(this, name));
            main.post(() -> {
                if (!ROUTE_LIST.equals(route)) return;
                applyList(out);
            });
        } else if (currentSlug != null) {
            Status status = Status.read(this, currentSlug);
            Metrics metrics = null;
            Storage.Snapshot storage = null;
            if (ROUTE_SERVER.equals(current) && tab == 2) {
                metrics = Metrics.parse(Api.metrics(Bin.serverDir(this, currentSlug)));
                // Walking folders is IO: this thread does it, the UI only prints the result.
                storage = Storage.snapshot(this, currentSlug);
            }
            final Metrics samples = metrics;
            final Storage.Snapshot sizes = storage;
            main.post(() -> {
                if (ROUTE_LIST.equals(route) || !currentSlug.equals(slug)) return;
                applyStatus(status);
                if (tab == 2 && metricsPage != null) {
                    metricsPage.apply(samples, status);
                    metricsPage.applyStorage(sizes);
                }
            });
        }
    }

    private void applyList(Map<String, Status> statuses) {
        if (installLabel != null && Setup.installing()) installLabel.setText(Setup.statusLine());
        if (Setup.installing() != builtInstalling || !Setup.error().equals(builtError)) {
            showList();
            return;
        }
        if (!statuses.keySet().equals(cards.keySet())) {
            showList();
            return;
        }
        for (Map.Entry<String, Status> entry : statuses.entrySet()) {
            Card card = cards.get(entry.getKey());
            if (card != null) card.bind(entry.getValue());
        }
    }

    private void onSetupChanged() {
        main.post(() -> {
            if (ROUTE_LIST.equals(route)) showList();
        });
    }

    // ---- helpers ------------------------------------------------------

    private static String lanAddress() {
        return Net.lanAddress();
    }

    static String lanAddressForPacks() {
        return Net.lanAddressForPacks();
    }

    private void toast(String text) {
        runOnUiThread(() -> android.widget.Toast.makeText(this, text,
                android.widget.Toast.LENGTH_SHORT).show());
    }
}
