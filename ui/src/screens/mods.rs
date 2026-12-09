use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::mods::{compact_number, kind_label};
use horizon_core::nav::Route;

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    back_button, button, card, empty_state, material_theme, section_label, top_bar, ButtonKind,
};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    slug: &str,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    if app.mod_loaded_slug.as_deref() != Some(slug) {
        app.mod_loaded_slug = Some(slug.to_string());
        app.mod_results.clear();
        app.mod_offset = 0;
        app.load_mods(window, cx);
    }
    if app.pick_mod {
        app.pick_mod = false;
        app.choose_mod(window, cx);
    }

    let back = back_button("mods-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();
    let import = button("mods-import", "Import", ButtonKind::Primary)
        .on_click(cx.listener(|this, _, _, cx| {
            this.pick_mod = true;
            cx.notify();
        }))
        .into_any();
    let name = app.server_name(slug);

    let mut body = div()
        .id("mods-scroll")
        .flex_1()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))

        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pb_6();

    let source = app.mod_source.clone();
    let browse = button(
        "mods-browse",
        "Browse",
        if source == "horizon" {
            ButtonKind::Primary
        } else {
            ButtonKind::Secondary
        },
    )
    .on_click(cx.listener(|this, _, window, cx| {
        this.mod_source = "horizon".into();
        this.mod_offset = 0;
        this.mod_results.clear();
        this.load_mods(window, cx);
    }))
    .into_any();
    let search = button(
        "mods-search",
        "Search",
        if source == "modrinth" {
            ButtonKind::Primary
        } else {
            ButtonKind::Secondary
        },
    )
    .on_click(cx.listener(|this, _, window, cx| {
        this.mod_source = "modrinth".into();
        this.mod_offset = 0;
        this.mod_results.clear();
        this.load_mods(window, cx);
    }))
    .into_any();

    let query = app.fields.text(FieldId::ModQuery).to_string();
    let field = app.fields.field(FieldId::ModQuery);
    let query_input = gpui_mobile::components::material::TextInput::<HorizonApp>::new(
        "mod-query",
        material_theme(),
    )
    .placeholder("Search Modrinth or the registry")
    .value(&query)
    .cursor(field.cursor)
    .selection(field.selection)
    .focused(app.fields.focused == Some(FieldId::ModQuery))
    .keyboard_type(gpui_mobile::KeyboardType::Default)
    .on_tap_notify(|_| crate::components::request_focus(FieldId::ModQuery))
    .render(cx);
    let query_button = button("mods-query", "Search", ButtonKind::Primary)
        .on_click(cx.listener(|this, _, window, cx| {
            this.mod_offset = 0;
            this.mod_results.clear();
            this.load_mods(window, cx);
        }))
        .into_any();

    body = body.child(
        card()
            .child(section_label("CONTENT"))
            .child(div().flex().flex_row().gap_2().child(browse).child(search))
            .child(
                div()
                    .flex()
                    .flex_row()
                    .items_end()
                    .gap_2()
                    .child(div().flex_1().child(query_input))
                    .child(query_button),
            )
            .when(app.mod_loading, |d| {
                d.child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::MUTED))
                        .child("Loading content…"),
                )
            })
            .when_some(app.mod_error.clone(), |d, error| {
                d.child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::BAD))
                        .child(error),
                )
            }),
    );

    if !app.installed_mods.is_empty() {
        let mut installed = card().child(section_label("INSTALLED"));
        let installed_rows = app.installed_mods.clone();
        for entry in installed_rows {
            let remove_id = entry.id.clone();
            let remove_source = entry.source.clone();
            let remove_slug = slug.to_string();
            installed = installed.child(
                div()
                    .flex()
                    .flex_row()
                    .items_center()
                    .gap_2()
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .flex_1()
                            .child(div().text_sm().child(entry.name.clone()))
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(theme::color(theme::MUTED))
                                    .child(format!(
                                        "{} · {}",
                                        kind_label(&entry.kind),
                                        entry.version
                                    )),
                            ),
                    )
                    .child(
                        button("mod-remove", "Remove", ButtonKind::Danger)
                            .on_click(cx.listener(move |this, _, window, cx| {
                                this.run_action(
                                    "removeMod",
                                    serde_json::json!({
                                        "slug": remove_slug.clone(),
                                        "id": remove_id.clone(),
                                        "source": remove_source.clone()
                                    }),
                                    window,
                                    cx,
                                );
                            }))
                            .into_any(),
                    ),
            );
        }
        body = body.child(installed);
    }

    if app.mod_results.is_empty() && !app.mod_loading && app.mod_error.is_none() {
        body = body.child(empty_state(
            "Nothing here yet",
            "Browse the Horizon registry, search Modrinth, or import a local .hmod.",
            None,
        ));
    }

    let results = app.mod_results.clone();
    for result in results {
        let project = serde_json::json!({
            "id": result.id,
            "slug": result.slug,
            "name": result.name,
            "summary": result.summary,
            "author": result.author,
            "kind": result.kind,
            "source": result.source,
            "page": result.page
        });
        let install_slug = slug.to_string();
        let installed = result.installed;
        let installing = app.busy.contains("installMod") && !installed;
        let blocked = (result.kind == "modpack" && result.source == "modrinth")
            || result.reason.to_lowercase().contains("doesn't run");
        let mut card = card()
            .child(
                div()
                    .flex()
                    .flex_row()
                    .items_center()
                    .child(
                        div()
                            .flex()
                            .flex_col()
                            .flex_1()
                            .child(
                                div()
                                    .text_base()
                                    .font_family(theme::DISPLAY)
                                    .child(result.name.clone()),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(theme::color(theme::MUTED))
                                    .child(format!(
                                        "{} · {} · {} downloads",
                                        kind_label(&result.kind),
                                        if result.author.is_empty() {
                                            "unknown"
                                        } else {
                                            &result.author
                                        },
                                        compact_number(result.downloads)
                                    )),
                            ),
                    )
                    .child(
                        button(
                            "mod-install",
                            if installed {
                                "Installed"
                            } else if installing {
                                "Installing"
                            } else if blocked {
                                "Unavailable"
                            } else {
                                "Install"
                            },
                            ButtonKind::Primary,
                        )
                        .disabled(installed || blocked || installing)
                        .on_click(cx.listener(move |this, _, window, cx| {
                            this.run_action(
                                "installMod",
                                serde_json::json!({
                                    "slug": install_slug.clone(),
                                    "project": project.clone()
                                }),
                                window,
                                cx,
                            );
                        }))
                        .into_any(),
                    ),
            )
            .child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::MUTED))
                    .child(result.summary.clone()),
            )
            .when(!result.reason.is_empty(), |d| {
                d.child(
                    div()
                        .text_xs()
                        .text_color(theme::color(theme::WARN))
                        .child(result.reason.clone()),
                )
            });
        if !result.page.is_empty() {
            let page = result.page.clone();
            card = card.child(
                button("mod-page", "Details", ButtonKind::Ghost)
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.run_action(
                            "openUrl",
                            serde_json::json!({ "url": page.clone() }),
                            window,
                            cx,
                        );
                    }))
                    .into_any(),
            );
        }
        body = body.child(card);
    }

    if app.mod_source == "modrinth" && (app.mod_offset as u64 + 20) < app.mod_total {
        body = body.child(
            button("mods-more", "Load more", ButtonKind::Secondary)
                .on_click(cx.listener(|this, _, window, cx| {
                    this.mod_offset += 20;
                    this.load_mods(window, cx);
                }))
                .into_any(),
        );
    }

    let _ = Route::Servers;
    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar(
            "Mods",
            name,
            theme::MUTED,
            Some(back),
            Some(import),
        ))
        .child(body)
        .into_any_element()
}
