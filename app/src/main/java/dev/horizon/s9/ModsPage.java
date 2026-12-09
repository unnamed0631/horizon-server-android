package dev.horizon.s9;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * The mod browser, as the desktop launcher has it: a kind (mods, modpacks, resource packs, data
 * packs), a source (Horizon's registry, Modrinth, CurseForge soon), a search, and what runs here.
 * A row installs through {@link Install}; "Installed" manages what this server has.
 *
 * A server is not a launcher: it runs Horizon content and what the port tool carries over, hands
 * resource packs to players and loads data packs in its world. Shader packs are not offered.
 */
final class ModsPage {
    private final Activity activity;
    private final String slug;
    private final BooleanSupplier running;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final LinearLayout root;
    private final LinearLayout kindRow, sourceRow, results;
    private final View kindBox, sourceBox, searchRow, optionsRow;
    private Button installedButton;
    private final EditText search;
    private final Switch onlyWorking;
    private final Spinner sort;
    private final TextView note, more;
    private final ScrollView scroll;

    private Catalog.Kind kind = Catalog.Kind.MOD;
    private Catalog.Source source = Catalog.Source.HORIZON;
    private String sortKey = "relevance";
    private String query = "";
    private boolean installedView;

    private final List<Catalog.Project> registry = new ArrayList<>();
    private final List<Catalog.Project> hits = new ArrayList<>();
    private List<Installed.Record> installed = new ArrayList<>();
    private int page;
    private int generation;
    private boolean registryLoading;
    private String registryError = "";
    private final List<Catalog.Project> shown = new ArrayList<>();

    ModsPage(Activity activity, String slug, BooleanSupplier running) {
        this.activity = activity;
        this.slug = slug;
        this.running = running;

        root = Ui.column(activity);
        int p = Ui.dp(activity, Ui.MARGIN);
        root.setPadding(p, Ui.dp(activity, 4), p, 0);

        LinearLayout header = Ui.row(activity);
        header.addView(Ui.text(activity, "Mods", Ui.TITLE, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        installedButton = Ui.secondary(activity, "Installed", this::toggleInstalled);
        LinearLayout.LayoutParams ib = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 40));
        ib.leftMargin = Ui.dp(activity, 6);
        header.addView(installedButton, ib);
        Button importButton = Ui.secondary(activity, "Import", this::pick);
        header.addView(importButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 40)));
        root.addView(header);

        kindRow = Ui.row(activity);
        kindBox = chipScroll(kindRow);
        root.addView(kindBox);

        sourceRow = Ui.row(activity);
        sourceBox = chipScroll(sourceRow);
        root.addView(sourceBox);

        LinearLayout searchRowBox = Ui.row(activity);
        search = Ui.field(activity, "Search " + kind.noun(), "");
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, action, event) -> {
            submit();
            return true;
        });
        searchRowBox.addView(search, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button go = Ui.secondary(activity, "Search", this::submit);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        goLp.leftMargin = Ui.dp(activity, 8);
        searchRowBox.addView(go, goLp);
        searchRow = searchRowBox;
        root.addView(searchRow);

        LinearLayout options = Ui.row(activity);
        optionsRow = options;
        onlyWorking = new Switch(activity);
        onlyWorking.setChecked(true);
        onlyWorking.setContentDescription("Only what runs on this server");
        options.addView(onlyWorking, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView onlyLabel = Ui.text(activity, "Only what runs here", Ui.LABEL, Ui.MUTED, false);
        onlyLabel.setPadding(0, 0, Ui.dp(activity, 12), 0);
        options.addView(onlyLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sort = new Spinner(activity);
        String[] sorts = {"Best match", "Downloads", "Newest"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, sorts);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sort.setAdapter(adapter);
        sort.setContentDescription("Sort results");
        options.addView(sort);
        root.addView(options);

        note = Ui.text(activity, "", Ui.LABEL, Ui.MUTED, false);
        note.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 8));
        root.addView(note);

        results = Ui.column(activity);
        scroll = new ScrollView(activity);
        scroll.addView(results);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        more = Ui.secondary(activity, "Load more", this::loadMore);
        LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        moreLp.bottomMargin = Ui.dp(activity, Ui.MARGIN);
        moreLp.topMargin = Ui.dp(activity, 8);
        root.addView(more, moreLp);

        onlyWorking.setOnCheckedChangeListener((v, checked) -> {
            page = 0;
            searchNow();
        });
        sort.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int pos,
                                       long id) {
                sortKey = pos == 0 ? "relevance" : pos == 1 ? "downloads" : "newest";
                page = 0;
                searchNow();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
    }

    View view() {
        return root;
    }

    /** Called when the page is shown: keep the list, refresh what is installed. */
    void refresh() {
        installed = Installed.load(activity, slug);
        buildChips();
        if (shown.isEmpty()) searchNow();
        else if (installedView) renderInstalled();
        else renderResults();
    }

    // ---- chrome -----------------------------------------------------------

    private View chipScroll(LinearLayout row) {
        android.widget.HorizontalScrollView box = new android.widget.HorizontalScrollView(activity);
        box.setHorizontalScrollBarEnabled(false);
        box.addView(row);
        return box;
    }

    private void buildChips() {
        kindRow.removeAllViews();
        for (Catalog.Kind k : Catalog.Kind.tabs()) {
            Button b = chip(k.label, k == kind);
            b.setOnClickListener(v -> {
                kind = k;
                if (k == Catalog.Kind.DATA_PACK) source = Catalog.Source.MODRINTH;
                if (k == Catalog.Kind.MODPACK && source == Catalog.Source.MODRINTH) {
                    // Java modpacks are not installable here; the note says why.
                }
                search.setText("");
                query = "";
                search.setHint("Search " + k.noun());
                page = 0;
                buildChips();
                searchNow();
            });
            kindRow.addView(b);
        }
        sourceRow.removeAllViews();
        for (Catalog.Source s : Catalog.Source.values()) {
            Button b = chip(s.label, s == source);
            boolean usable = s != Catalog.Source.CURSEFORGE;
            b.setEnabled(usable);
            b.setAlpha(usable ? 1f : 0.45f);
            b.setOnClickListener(v -> {
                source = s;
                page = 0;
                buildChips();
                searchNow();
            });
            sourceRow.addView(b);
        }
    }

    private Button chip(String label, boolean on) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(Ui.SMALL);
        b.setTextColor(on ? Ui.BG : Ui.TEXT);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(on ? Ui.rounded(activity, Ui.ACCENT, 20)
                : Ui.rounded(activity, Ui.SURFACE2, 20));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(Ui.dp(activity, 40));
        b.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 40));
        lp.rightMargin = Ui.dp(activity, 6);
        lp.topMargin = Ui.dp(activity, 6);
        b.setLayoutParams(lp);
        return b;
    }

    private void submit() {
        query = search.getText().toString().trim();
        page = 0;
        searchNow();
    }

    private void loadMore() {
        page++;
        searchNow();
    }

    private void toggleInstalled() {
        installedView = !installedView;
        installed = Installed.load(activity, slug);
        boolean browse = !installedView;
        installedButton.setText(installedView ? "Browse" : "Installed");
        kindBox.setVisibility(browse ? View.VISIBLE : View.GONE);
        sourceBox.setVisibility(browse ? View.VISIBLE : View.GONE);
        searchRow.setVisibility(browse ? View.VISIBLE : View.GONE);
        optionsRow.setVisibility(browse ? View.VISIBLE : View.GONE);
        if (installedView) renderInstalled();
        else searchNow();
    }

    // ---- search -----------------------------------------------------------

    private void searchNow() {
        final int gen = ++generation;
        installed = Installed.load(activity, slug);
        if (source == Catalog.Source.HORIZON) {
            note.setText("From Horizon's registry: reviewed mods, resource packs and modpacks.");
            if (kind == Catalog.Kind.DATA_PACK) {
                results.removeAllViews();
                results.addView(Ui.empty(activity, "No data packs in the registry",
                        "Horizon's registry lists mods, modpacks and resource packs. Data packs come "
                                + "from Modrinth.", "Open Modrinth", () -> {
                            source = Catalog.Source.MODRINTH;
                            buildChips();
                            searchNow();
                        }));
                more.setVisibility(View.GONE);
                return;
            }
            ensureRegistry(gen);
        } else if (source == Catalog.Source.CURSEFORGE) {
            results.removeAllViews();
            results.addView(Ui.empty(activity, "CurseForge is coming soon",
                    "Its API needs a paid key, so nothing is searched or installed from it yet.",
                    null, null));
            more.setVisibility(View.GONE);
        } else {
            if (kind == Catalog.Kind.MODPACK) {
                results.removeAllViews();
                results.addView(Ui.empty(activity, "Java modpacks can't run here",
                        "A Modrinth modpack is Java code and needs the desktop launcher's port "
                                + "pipeline. Mods, resource packs and data packs install fine.",
                        "Show Horizon modpacks", () -> {
                            source = Catalog.Source.HORIZON;
                            buildChips();
                            searchNow();
                        }));
                more.setVisibility(View.GONE);
                note.setText("Modrinth modpacks need the desktop launcher.");
                return;
            }
            note.setText("From Modrinth, for Minecraft " + Catalog.GAME
                    + (onlyWorking.isChecked() ? "." : ", any version."));
            searchModrinth(gen);
        }
    }

    private void ensureRegistry(int gen) {
        if (!registry.isEmpty()) {
            filterRegistry();
            return;
        }
        if (registryLoading) return;
        registryLoading = true;
        results.removeAllViews();
        results.addView(Ui.loading(activity, "Reading Horizon's registry\u2026"));
        more.setVisibility(View.GONE);
        new Thread(() -> {
            List<Catalog.Project> list = new ArrayList<>();
            String error = "";
            try {
                String json = registryJson();
                list = Catalog.parseRegistry(json, ratings());
            } catch (Exception e) {
                error = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
            }
            final List<Catalog.Project> parsed = list;
            final String why = error;
            main.post(() -> {
                registryLoading = false;
                if (gen != generation) return;
                registry.clear();
                registry.addAll(parsed);
                registryError = why;
                if (registry.isEmpty()) {
                    results.removeAllViews();
                    results.addView(Ui.empty(activity, "The registry didn't answer", why,
                            "Try again", this::searchNow));
                    return;
                }
                filterRegistry();
            });
        }, "registry").start();
    }

    /** The index, from the network or the copy kept last time (ten minutes fresh). */
    private String registryJson() throws Exception {
        File cache = new File(activity.getCacheDir(), "horizon-index.json");
        if (cache.isFile() && System.currentTimeMillis() - cache.lastModified() < 600_000) {
            return Toml.read(cache);
        }
        String text = Net.get(Catalog.REGISTRY);
        try {
            Toml.write(cache, text);
        } catch (Exception ignored) {
            // A cache that can't be written only costs a fetch next time.
        }
        return text;
    }

    private java.util.Map<String, float[]> ratings() {
        java.util.Map<String, float[]> out = new java.util.HashMap<>();
        try {
            File cache = new File(activity.getCacheDir(), "horizon-ratings.json");
            String text;
            if (cache.isFile() && System.currentTimeMillis() - cache.lastModified() < 600_000) {
                text = Toml.read(cache);
            } else {
                text = Net.get(Catalog.RATINGS);
                Toml.write(cache, text);
            }
            out.putAll(Catalog.parseRatings(text));
        } catch (Exception ignored) {
            // Downloads only, as the launcher does when the ratings service is down.
        }
        return out;
    }

    private void filterRegistry() {
        String q = query.toLowerCase(Locale.ROOT);
        List<Catalog.Project> found = new ArrayList<>();
        for (Catalog.Project p : registry) {
            if (p.kind != kind) continue;
            if (!q.isEmpty() && !(p.title.toLowerCase(Locale.ROOT).contains(q)
                    || p.summary.toLowerCase(Locale.ROOT).contains(q))) continue;
            if (onlyWorking.isChecked() && p.support() == Catalog.Support.NO) continue;
            found.add(p);
        }
        if ("downloads".equals(sortKey)) {
            found.sort((a, b) -> Long.compare(b.downloads, a.downloads));
        } else if ("newest".equals(sortKey)) {
            found.sort((a, b) -> {
                String av = a.best() == null ? "" : a.best().published;
                String bv = b.best() == null ? "" : b.best().published;
                return bv.compareTo(av);
            });
        }
        int from = Math.min(found.size(), page * 20);
        int to = Math.min(found.size(), from + 20);
        if (page == 0) {
            shown.clear();
            results.removeAllViews();
        }
        List<Catalog.Project> next = found.subList(from, to);
        shown.addAll(next);
        for (Catalog.Project p : next) results.addView(row(p));
        if (found.isEmpty()) {
            results.addView(Ui.empty(activity, "Nothing here yet",
                    query.isEmpty() ? "No " + kind.noun() + " in this source yet."
                            : "No " + kind.noun() + " match \u201c" + query + "\u201d.",
                    null, null));
        }
        more.setVisibility(to < found.size() ? View.VISIBLE : View.GONE);
        more.setText("Load more (" + (found.size() - to) + ")");
        if (shown.isEmpty() && !found.isEmpty()) scroll.scrollTo(0, 0);
    }

    private void searchModrinth(int gen) {
        final int requestedPage = page;
        if (requestedPage == 0) {
            results.removeAllViews();
            results.addView(Ui.loading(activity, "Searching Modrinth\u2026"));
        }
        more.setVisibility(View.GONE);
        final int offset = requestedPage * 20;
        new Thread(() -> {
            List<Catalog.Project> found = new ArrayList<>();
            String total = "0";
            String error = "";
            try {
                String json = Net.get(Catalog.searchUrl(query, kind, onlyWorking.isChecked(),
                        offset, sortKey));
                found = Catalog.parseModrinthSearch(json, kind);
                total = Catalog.hits(json);
            } catch (Exception e) {
                error = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
            }
            final List<Catalog.Project> parsed = found;
            final String why = error;
            final String totalHits = total;
            main.post(() -> {
                if (gen != generation) return;
                if (requestedPage == 0) results.removeAllViews();
                if (parsed.isEmpty() && requestedPage == 0) {
                    results.addView(Ui.empty(activity, why.isEmpty() ? "No results" : "Modrinth didn't answer",
                            why.isEmpty() ? "Try another search, or turn off \u201cOnly what runs here\u201d."
                                    : why,
                            why.isEmpty() ? null : "Try again", this::searchNow));
                    more.setVisibility(View.GONE);
                    return;
                }
                for (Catalog.Project p : parsed) {
                    results.addView(row(p));
                }
                boolean moreLeft = (offset + parsed.size()) < Integer.parseInt(totalHits);
                more.setVisibility(moreLeft ? View.VISIBLE : View.GONE);
                more.setText("Load more");
            });
        }, "modrinth").start();
    }

    // ---- rows -------------------------------------------------------------

    private View row(Catalog.Project project) {
        LinearLayout card = Ui.card(activity);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> details(project));

        LinearLayout top = Ui.row(activity);
        top.addView(icon(project), new LinearLayout.LayoutParams(
                Ui.dp(activity, 44), Ui.dp(activity, 44)));
        LinearLayout titles = Ui.column(activity);
        titles.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        TextView title = Ui.text(activity, project.title, Ui.BODY, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(title);
        TextView author = Ui.text(activity, project.authorLine(), Ui.LABEL, Ui.MUTED, false);
        titles.addView(author);
        top.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Installed.Record record = Installed.find(installed, project.source, project.id);
        Button action = small(record != null ? "Installed" : "Install",
                record == null ? () -> install(project) : null);
        action.setEnabled(record == null);
        top.addView(action);
        card.addView(top);

        TextView summary = Ui.text(activity, project.summary, Ui.SMALL, Ui.MUTED, false);
        summary.setMaxLines(2);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary.setPadding(0, Ui.dp(activity, 6), 0, 0);
        card.addView(summary);

        Catalog.Support support = project.support();
        StringBuilder meta = new StringBuilder();
        if (project.ratingCount > 0) {
            meta.append(String.format(Locale.US, "\u2605 %.1f (%d)", project.rating,
                    project.ratingCount));
        } else if (project.follows > 0) {
            meta.append(compact(project.follows)).append(" follows");
        }
        if (project.downloads > 0) {
            if (meta.length() > 0) meta.append("  \u00b7  ");
            meta.append(compact(project.downloads)).append(" downloads");
        }
        if (support != Catalog.Support.WORKS) {
            if (meta.length() > 0) meta.append("  \u00b7  ");
            meta.append(support.label);
        }
        TextView metaView = Ui.text(activity, meta.toString(), Ui.LABEL,
                support == Catalog.Support.NO ? Ui.BAD
                        : support == Catalog.Support.PARTLY ? Ui.WARN : Ui.MUTED, false);
        metaView.setPadding(0, Ui.dp(activity, 6), 0, 0);
        card.addView(metaView);
        return card;
    }

    private View icon(Catalog.Project project) {
        FrameLayout frame = new FrameLayout(activity);
        frame.setBackground(Ui.rounded(activity, Ui.SURFACE2, 12));
        TextView letter = Ui.text(activity, project.title.isEmpty() ? "?"
                : project.title.substring(0, 1).toUpperCase(Locale.ROOT), Ui.H2, Ui.MUTED, true);
        letter.setGravity(Gravity.CENTER);
        frame.addView(letter, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!project.icon.isEmpty()) {
            ImageView image = new ImageView(activity);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setClipToOutline(true);
            frame.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            Icons.load(project.icon, image);
        }
        return frame;
    }

    private Button small(String label, Runnable click) {
        Button b = new Button(activity);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(Ui.SMALL);
        b.setTextColor(click == null ? Ui.MUTED : Ui.TEXT);
        b.setBackground(click == null ? Ui.rounded(activity, Ui.SURFACE2, 12)
                : Ui.bordered(activity, Ui.SURFACE2, Ui.BORDER, 12));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(Ui.dp(activity, 40));
        b.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0);
        if (click != null) b.setOnClickListener(v -> click.run());
        return b;
    }

    private static String compact(long value) {
        if (value >= 1_000_000) return String.format(Locale.US, "%.1fM", value / 1_000_000.0);
        if (value >= 1_000) return String.format(Locale.US, "%.1fK", value / 1_000.0);
        return String.valueOf(value);
    }

    // ---- details ----------------------------------------------------------

    private void details(Catalog.Project project) {
        if (project.source == Catalog.Source.MODRINTH && project.body.isEmpty()) {
            results.post(() -> toast("Loading " + project.title + "\u2026"));
            new Thread(() -> {
                try {
                    Catalog.finishModrinthProject(
                            Net.get(Catalog.MODRINTH + "/project/" + Catalog.enc(project.id)),
                            project);
                } catch (Exception ignored) {
                    // The dialog still shows the summary and the page link.
                }
                main.post(() -> detailsDialog(project));
            }, "project").start();
            return;
        }
        detailsDialog(project);
    }

    private void detailsDialog(Catalog.Project project) {
        LinearLayout box = Ui.column(activity);
        int p = Ui.dp(activity, Ui.MARGIN);
        box.setPadding(p, p, p, p);

        LinearLayout top = Ui.row(activity);
        top.addView(icon(project), new LinearLayout.LayoutParams(
                Ui.dp(activity, 48), Ui.dp(activity, 48)));
        LinearLayout titles = Ui.column(activity);
        titles.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        titles.addView(Ui.text(activity, project.title, Ui.H2, Ui.TEXT, true));
        titles.addView(Ui.text(activity, project.authorLine(), Ui.LABEL, Ui.MUTED, false));
        top.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(top);

        Catalog.Support support = project.support();
        String reason = Catalog.reason(project);
        TextView verdict = Ui.text(activity,
                support.label + (reason.isEmpty() ? "" : "  \u00b7  " + reason), Ui.SMALL,
                support == Catalog.Support.NO ? Ui.BAD
                        : support == Catalog.Support.PARTLY ? Ui.WARN : Ui.OK, false);
        verdict.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 8));
        box.addView(verdict);

        Installed.Record record = Installed.find(installed, project.source, project.id);
        LinearLayout actions = Ui.row(activity);
        Button doIt = Ui.secondary(activity, record == null ? "Install" : "Installed",
                record == null ? () -> {
                    if (detailDialog != null) detailDialog.dismiss();
                    install(project);
                } : null);
        doIt.setEnabled(record == null);
        actions.addView(doIt, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!project.sourceUrl.isEmpty()) {
            Button link = Ui.secondary(activity, "Source", () ->
                    open(project.sourceUrl));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(activity, 6);
            actions.addView(link, lp);
        }
        Button page = Ui.secondary(activity, "Page", () -> open(project.page));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = Ui.dp(activity, 6);
        actions.addView(page, lp2);
        box.addView(actions);

        TextView body = Ui.text(activity, "", Ui.SMALL, Ui.TEXT, false);
        body.setText(Markdown.render(project.body.isEmpty() ? project.summary : project.body,
                Ui.SMALL));
        body.setTextIsSelectable(true);
        body.setPadding(0, Ui.dp(activity, 10), 0, 0);
        body.setLineSpacing(0, 1.15f);
        ScrollView scrollBody = new ScrollView(activity);
        scrollBody.addView(body);
        box.addView(scrollBody, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 340)));

        detailDialog = new AlertDialog.Builder(activity)
                .setView(box)
                .setNegativeButton("Close", null)
                .create();
        detailDialog.show();
    }

    private AlertDialog detailDialog;

    private void open(String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("No browser for that link");
        }
    }

    // ---- install ----------------------------------------------------------

    private void install(Catalog.Project project) {
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        TextView label = Ui.text(activity, "Starting\u2026", Ui.SMALL, Ui.TEXT, false);
        LinearLayout box = Ui.column(activity);
        int p = Ui.dp(activity, Ui.MARGIN);
        box.setPadding(p, p, p, p);
        box.addView(label);
        box.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 8)));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Installing " + project.title)
                .setView(box)
                .setCancelable(false)
                .create();
        dialog.show();

        new Thread(() -> {
            String error = null;
            try {
                Install.run(activity, slug, project, registry, (text, percent) -> main.post(() -> {
                    label.setText(text);
                    if (percent >= 0) bar.setProgress(percent);
                }));
            } catch (Exception e) {
                error = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
                Log.add(slug, "!! install failed: " + error);
            }
            final String why = error;
            main.post(() -> {
                dialog.dismiss();
                installed = Installed.load(activity, slug);
                if (why == null) {
                    toast(project.title + " installed"
                            + (running.getAsBoolean() ? "; restart the server to load it" : ""));
                } else {
                    new AlertDialog.Builder(activity)
                            .setTitle("Could not install " + project.title)
                            .setMessage(why)
                            .setPositiveButton("OK", null)
                            .show();
                }
                if (installedView) renderInstalled();
                else searchNow();
            });
        }, "install").start();
    }

    // ---- installed --------------------------------------------------------

    private void renderInstalled() {
        shown.clear();
        results.removeAllViews();
        more.setVisibility(View.GONE);
        note.setText("What the browser installed into this server. The console is the truth about "
                + "what the engine loaded.");
        installed = Installed.load(activity, slug);
        if (installed.isEmpty()) {
            results.addView(Ui.empty(activity, "Nothing installed yet",
                    "Browse a source, or import a .hmod file. Installed mods appear here with a way "
                            + "to remove them.", "Browse", this::toggleInstalled));
            return;
        }
        for (Installed.Record record : installed) results.addView(installedRow(record));
    }

    private View installedRow(Installed.Record record) {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.text(activity, record.title, Ui.BODY, Ui.TEXT, true));
        String kindLabel = record.kind.isEmpty() ? record.source.toLowerCase(Locale.ROOT)
                : record.kind.toLowerCase(Locale.ROOT).replace('_', ' ');
        TextView meta = Ui.text(activity, kindLabel + "  \u00b7  " + record.source
                + (record.version.isEmpty() ? "" : "  \u00b7  " + record.version), Ui.LABEL,
                Ui.MUTED, false);
        meta.setPadding(0, Ui.dp(activity, 2), 0, 0);
        card.addView(meta);
        if (!record.note.isEmpty()) {
            TextView noteView = Ui.text(activity, record.note, Ui.LABEL, Ui.WARN, false);
            noteView.setPadding(0, Ui.dp(activity, 6), 0, 0);
            card.addView(noteView);
        }

        LinearLayout actions = Ui.row(activity);
        actions.setPadding(0, Ui.dp(activity, 10), 0, 0);
        if ("MOD".equals(record.kind)) {
            String modId = new File(record.path).getName().replace(".hmod", "");
            Switch toggle = new Switch(activity);
            toggle.setChecked(ModList.enabled(ModList.file(activity, slug), modId));
            toggle.setContentDescription("Run " + record.title);
            toggle.setOnCheckedChangeListener((v, checked) -> {
                if (!ModList.setEnabled(ModList.file(activity, slug), modId, checked)) {
                    toggle.setChecked(!checked);
                    toast("Could not write horizon-mods.txt");
                }
            });
            actions.addView(toggle);
            TextView label = Ui.text(activity, "Run with the server", Ui.LABEL, Ui.MUTED, false);
            label.setPadding(Ui.dp(activity, 8), 0, 0, 0);
            actions.addView(label, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            actions.addView(new View(activity), new LinearLayout.LayoutParams(
                    0, 1, 1f));
        }
        Button remove = Ui.danger(activity, "Remove", () -> confirmRemove(record));
        actions.addView(remove);
        card.addView(actions);
        return card;
    }

    private void confirmRemove(Installed.Record record) {
        new AlertDialog.Builder(activity)
                .setTitle("Remove " + record.title + "?")
                .setMessage("Its files are deleted from this server. The world is not touched.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d, w) -> {
                    remove(record);
                    renderInstalled();
                })
                .show();
    }

    private void remove(Installed.Record record) {
        if (record.path == null || record.path.isEmpty()) {
            // A modpack was installed as its individual mods: remove the record, not the server.
            List<Installed.Record> records = Installed.load(activity, slug);
            records.removeIf(r -> r.id.equals(record.id) && r.source.equals(record.source));
            Installed.save(activity, slug, records);
            installed = records;
            toast(record.title + " removed from the list");
            return;
        }
        if ("MOD".equals(record.kind)) {
            ModList.setEnabled(ModList.file(activity, slug),
                    new File(record.path).getName().replace(".hmod", ""), false);
        }
        File target = new File(Bin.serverDir(activity, slug), record.path);
        Install.deleteTree(target);
        if (record.path.startsWith(Packs.DIR + "/")) {
            // The pack is gone: drop the keys that point players at it.
            File toml = new File(Bin.serverDir(activity, slug), "server.toml");
            String text = Toml.read(toml);
            if (!text.isEmpty()) {
                try {
                    Toml.write(toml, Packs.write(activity, slug, text, false, "", false));
                } catch (Exception ignored) {
                    // A dead URL is harmless; the file is gone.
                }
            }
        }
        List<Installed.Record> records = Installed.load(activity, slug);
        records.removeIf(r -> r.id.equals(record.id)
                && r.source.equalsIgnoreCase(record.source)
                && r.path.equals(record.path));
        Installed.save(activity, slug, records);
        installed = records;
        toast(record.title + " removed");
    }

    // ---- import a local .hmod --------------------------------------------

    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        activity.startActivityForResult(intent, MainActivity.REQ_MOD);
    }

    /** Called by the activity when the picker returns. */
    void importPicked(Uri uri) {
        new Thread(() -> {
            String error = null;
            String name = Imports.name(activity, uri, "mod.hmod");
            if (!name.toLowerCase(Locale.ROOT).endsWith(".hmod")) {
                error = "A Horizon mod is a .hmod file; this one is not";
            } else {
                try {
                    File dir = new File(Bin.serverDir(activity, slug), "horizon-mods");
                    File file = Imports.copy(activity, uri, dir, name);
                    String id = name.substring(0, name.length() - 5);
                    ModList.setEnabled(ModList.file(activity, slug), id, true);
                    List<Installed.Record> records = Installed.load(activity, slug);
                    Installed.Record record = new Installed.Record();
                    record.source = "IMPORTED";
                    record.kind = "MOD";
                    record.id = id;
                    record.title = id;
                    record.path = "horizon-mods/" + file.getName();
                    record.at = System.currentTimeMillis();
                    records.add(record);
                    Installed.save(activity, slug, records);
                } catch (Exception e) {
                    error = "Could not add the mod: " + e.getMessage();
                }
            }
            final String why = error;
            main.post(() -> {
                if (why != null) {
                    toast(why);
                    return;
                }
                toast("Mod added");
                installed = Installed.load(activity, slug);
                if (installedView) renderInstalled();
                else renderResults();
            });
        }, "mods-import").start();
    }

    // ---- misc -------------------------------------------------------------

    private void renderResults() {
        if (installedView) {
            renderInstalled();
            return;
        }
        if (!shown.isEmpty()) {
            results.removeAllViews();
            for (Catalog.Project project : shown) results.addView(row(project));
        }
    }

    private void toast(String text) {
        android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** The search summary line, for tests and the report. */
    String debugSummary() {
        return source + "/" + kind + "/" + query + " → " + hits.size();
    }
}
