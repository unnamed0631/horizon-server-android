use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::mods::{compact_number, kind_label, ModResult};

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    back_button, button, card, empty_state, material_theme, section_label, skeleton_card, top_bar,
    ButtonKind,
};
use crate::theme;

const KINDS: [(&str, &str); 4] = [
    ("mod", "Mods"),
    ("modpack", "Modpacks"),
    ("resource_pack", "Resource packs"),
    ("data_pack", "Data packs"),
];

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
    let import = button("mods-import", "Import", ButtonKind::Secondary)
        .compact()
        .on_click(cx.listener(|this, _, _, cx| {
            this.pick_mod = true;
            cx.notify();
        }))
        .into_any();
    let name = app.server_name(slug);

    let browse_active = app.mod_source == "horizon";
    let browse = mode_button("mods-browse", "Browse registry", browse_active)
        .on_click(cx.listener(|this, _, window, cx| {
            let kind = this.mod_kind.clone();
            start_load(this, "horizon", &kind, window, cx);
        }))
        .into_any();
    let search_active = app.mod_source == "modrinth";
    let search = mode_button("mods-search", "Search Modrinth", search_active)
        .on_click(cx.listener(|this, _, window, cx| {
            let kind = this.mod_kind.clone();
            start_load(this, "modrinth", &kind, window, cx);
        }))
        .into_any();

    let mut kind_row = div().flex().flex_row().flex_wrap().gap_2();
    for (kind, label) in KINDS {
        let active = app.mod_kind == kind;
        kind_row = kind_row.child(
            mode_button(format!("mod-kind-{kind}"), label, active)
                .compact()
                .on_click(cx.listener(move |this, _, window, cx| {
                    let source = this.mod_source.clone();
                    start_load(this, &source, kind, window, cx);
                }))
                .into_any(),
        );
    }

    let query = app.fields.text(FieldId::ModQuery).to_string();
    let field = app.fields.field(FieldId::ModQuery);
    let query_input = gpui_mobile::components::material::TextInput::<HorizonApp>::new(
        "mod-query",
        material_theme(),
    )
    .placeholder(if browse_active {
        "Filter the registry"
    } else {
        "Search Modrinth"
    })
    .value(&query)
    .cursor(field.cursor)
    .selection(field.selection)
    .focused(app.fields.focused == Some(FieldId::ModQuery))
    .keyboard_type(gpui_mobile::KeyboardType::Default)
    .on_tap_notify(|_| crate::components::request_focus(FieldId::ModQuery))
    .render(cx);
    let query_button = button("mods-query", "Search", ButtonKind::Primary)
        .on_click(cx.listener(|this, _, window, cx| {
            let source = this.mod_source.clone();
            let kind = this.mod_kind.clone();
            start_load(this, &source, &kind, window, cx);
        }))
        .into_any();

    let note = if browse_active {
        "Reviewed mods, resource packs and modpacks from Horizon's registry.".to_string()
    } else {
        format!(
            "Results from Modrinth for Minecraft {}.",
            app.app_state.selected_version
        )
    };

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
        .pb_6()
        .child(
            card()
                .child(section_label("CONTENT"))
                .child(div().flex().flex_row().gap_2().child(browse).child(search))
                .child(kind_row)
                .child(
                    div()
                        .flex()
                        .flex_row()
                        .items_end()
                        .gap_2()
                        .child(div().flex_1().child(query_input))
                        .child(query_button),
                )
                .child(
                    div()
                        .text_xs()
                        .text_color(theme::color(theme::MUTED))
                        .child(note),
                ),
        );

    if let Some(error) = app.mod_error.clone() {
        body = body.child(
            card()
                .child(section_label("CONNECTION"))
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::BAD_TEXT))
                        .child(error),
                )
                .child(
                    button("mods-retry", "Retry", ButtonKind::Secondary)
                        .on_click(cx.listener(|this, _, window, cx| {
                            let source = this.mod_source.clone();
                            let kind = this.mod_kind.clone();
                            start_load(this, &source, &kind, window, cx);
                        }))
                        .into_any(),
                ),
        );
    }

    let running = app.server.as_ref().is_some_and(|server| {
        matches!(
            server.state.as_str(),
            "ONLINE" | "PAUSED" | "STARTING" | "STOPPING"
        )
    });
    let installed = app.installed_mods.clone();
    let has_content_mods = installed.iter().any(|entry| entry.kind == "mod");
    let mut installed_card = card()
        .child(section_label(format!("INSTALLED · {}", installed.len())))
        .child(
            div()
                .text_xs()
                .text_color(theme::color(theme::MUTED))
                .child(if running {
                    "Content is installed for this server; restart it to apply changes."
                } else {
                    "Content in this server's mods, packs and data folders."
                }),
        )
        .when(has_content_mods, |d| {
            d.child(
                div()
                    .text_xs()
                    .text_color(theme::color(theme::WARN))
                    .child(
                        "The Horizon PC client must run the matching 0.11 client and have the \
                         same content mods; copy this server's horizon-mods/ folder and \
                         horizon-mods.txt to the client's game folder.",
                    ),
            )
        });
    if installed.is_empty() {
        installed_card = installed_card.child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child("Nothing installed yet."),
        );
    } else {
        for entry in installed {
            let remove_id = entry.id.clone();
            let remove_source = entry.source.clone();
            let remove_slug = slug.to_string();
            let remove_button_id = format!("mod-remove-{}", entry.id);
            installed_card = installed_card.child(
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
                            .min_w(px(0.0))
                            .child(
                                div()
                                    .text_sm()
                                    .text_color(theme::color(theme::TEXT))
                                    .truncate()
                                    .child(entry.name.clone()),
                            )
                            .child(
                                div()
                                    .text_xs()
                                    .text_color(theme::color(theme::MUTED))
                                    .child(format!(
                                        "{} · {} · {}",
                                        kind_label(&entry.kind),
                                        if entry.version.is_empty() {
                                            "unknown version"
                                        } else {
                                            &entry.version
                                        },
                                        entry.source
                                    )),
                            ),
                    )
                    .child(
                        button(remove_button_id, "Remove", ButtonKind::Danger)
                            .compact()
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
    }
    body = body.child(installed_card);

    let visible: Vec<ModResult> = app
        .mod_results
        .iter()
        .filter(|result| !browse_active || result.kind == app.mod_kind)
        .cloned()
        .collect();

    body = body.child(
        div()
            .flex()
            .flex_row()
            .items_center()
            .justify_between()
            .child(section_label(if browse_active {
                "REGISTRY"
            } else {
                "SEARCH RESULTS"
            }))
            .child(
                div()
                    .text_xs()
                    .text_color(theme::color(theme::MUTED))
                    .child(if visible.is_empty() {
                        String::new()
                    } else {
                        format!(
                            "{} shown{}",
                            visible.len(),
                            if browse_active {
                                String::new()
                            } else {
                                format!(" of {}", app.mod_total)
                            }
                        )
                    }),
            ),
    );

    if app.mod_loading && visible.is_empty() {
        body = body.child(skeleton_card()).child(skeleton_card());
    } else if visible.is_empty() && app.mod_error.is_none() {
        body = body.child(empty_state(
            if browse_active {
                "Nothing here yet"
            } else {
                "No results"
            },
            if browse_active {
                "No content of this kind matches the filter."
            } else {
                "Try another search or another kind."
            },
            None,
        ));
    } else {
        for result in visible {
            body = body.child(result_card(app, result, slug, window, cx));
        }
    }

    if app.mod_loading && !app.mod_results.is_empty() {
        body = body.child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child("Loading more…"),
        );
    }

    if !browse_active && (app.mod_offset as u64 + 20) < app.mod_total {
        body = body.child(
            button("mods-more", "Load more", ButtonKind::Secondary)
                .full()
                .on_click(cx.listener(|this, _, window, cx| {
                    this.mod_offset += 20;
                    this.load_mods(window, cx);
                }))
                .into_any(),
        );
    }

    let page = div()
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
        .into_any_element();

    if let Some(details) = app.mod_details.clone() {
        details_overlay(page, details, slug, cx)
    } else {
        page
    }
}

fn start_load(
    app: &mut HorizonApp,
    source: &str,
    kind: &str,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) {
    app.mod_source = source.to_string();
    app.mod_kind = kind.to_string();
    app.mod_generation = app.mod_generation.wrapping_add(1);
    app.mod_loading = false;
    app.mod_offset = 0;
    app.mod_results.clear();
    app.mod_error = None;
    app.load_mods(window, cx);
    cx.notify();
}

fn mode_button(
    id: impl Into<gpui::ElementId>,
    label: impl Into<gpui::SharedString>,
    active: bool,
) -> crate::components::Button {
    button(
        id,
        label,
        if active {
            ButtonKind::Primary
        } else {
            ButtonKind::Secondary
        },
    )
}

fn result_card(
    app: &mut HorizonApp,
    result: ModResult,
    slug: &str,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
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
    let blocked = result.blocked
        || (result.kind == "modpack" && result.source == "modrinth");
    let details_result = result.clone();
    let install_id = format!("mod-install-{}", result.id);
    let installed_id = format!("mod-installed-{}", result.id);
    let blocked_id = format!("mod-blocked-{}", result.id);
    let details_id = format!("mod-details-{}", result.id);

    let action = if installed {
        button(installed_id, "Installed", ButtonKind::Secondary)
            .disabled(true)
            .into_any()
    } else if blocked {
        button(blocked_id, "Unavailable", ButtonKind::Secondary)
            .disabled(true)
            .into_any()
    } else {
        button(
            install_id,
            if installing { "Installing" } else { "Install" },
            ButtonKind::Primary,
        )
        .disabled(installing)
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
        .into_any()
    };

    card()
        .child(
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
                        .min_w(px(0.0))
                        .child(
                            div()
                                .text_base()
                                .font_family(theme::DISPLAY)
                                .text_color(theme::color(theme::TEXT))
                                .truncate()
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
                .child(action),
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
        })
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap_2()
                .when(!result.version.is_empty(), |d| {
                    d.child(
                        div()
                            .text_xs()
                            .font_family(theme::MONO)
                            .text_color(theme::color(theme::MUTED))
                            .child(result.version.clone()),
                    )
                })
                .child(div().flex_1())
                .child(
                    button(details_id, "Details", ButtonKind::Ghost)
                        .compact()
                        .on_click(cx.listener(move |this, _, _, cx| {
                            this.mod_details = Some(details_result.clone());
                            cx.notify();
                        }))
                        .into_any(),
                ),
        )
        .into_any_element()
}

fn details_overlay(
    page: AnyElement,
    result: ModResult,
    slug: &str,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let close = cx.listener(|this, _, _, cx| {
        this.mod_details = None;
        cx.notify();
    });
    let install_slug = slug.to_string();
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
    let page_url = result.page.clone();
    let installed = result.installed;
    let blocked = result.blocked
        || (result.kind == "modpack" && result.source == "modrinth");

    let mut actions = div().flex().flex_row().gap_2();
    if !page_url.is_empty() {
        actions = actions.child(
            button("mod-details-open", "Open page", ButtonKind::Secondary)
                .on_click(cx.listener(move |this, _, window, cx| {
                    this.run_action(
                        "openUrl",
                        serde_json::json!({ "url": page_url.clone() }),
                        window,
                        cx,
                    );
                }))
                .into_any(),
        );
    }
    actions = actions.child(if installed {
        button("mod-details-install", "Installed", ButtonKind::Secondary)
            .disabled(true)
            .into_any()
    } else if blocked {
        button("mod-details-install", "Unavailable", ButtonKind::Secondary)
            .disabled(true)
            .into_any()
    } else {
        button("mod-details-install", "Install", ButtonKind::Primary)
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
            .into_any()
    });

    div()
        .relative()
        .size_full()
        .child(page)
        .child(
            div()
                .id("mod-details-scrim")
                .absolute()
                .top(px(0.0))
                .left(px(0.0))
                .size_full()
                .flex()
                .items_center()
                .justify_center()
                .px(px(theme::MARGIN))
                .bg(gpui::hsla(0.0, 0.0, 0.0, 0.66))
                .on_click(close)
                .child(
                    div()
                        .id("mod-details")
                        .w_full()
                        .max_w(px(380.0))
                        .on_click(|_, _, cx| cx.stop_propagation())
                        .child(
                            card()
                                .child(section_label("DETAILS"))
                                .child(
                                    div()
                                        .text_size(px(22.0))
                                        .font_family(theme::DISPLAY)
                                        .text_color(theme::color(theme::TEXT))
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
                                )
                                .child(
                                    div()
                                        .text_sm()
                                        .text_color(theme::color(theme::TEXT))
                                        .child(result.summary.clone()),
                                )
                                .when(!result.reason.is_empty(), |d| {
                                    d.child(
                                        div()
                                            .text_xs()
                                            .text_color(theme::color(theme::WARN))
                                            .child(result.reason.clone()),
                                    )
                                })
                                .child(actions)
                                .child(
                                    button("mod-details-close", "Close", ButtonKind::Ghost)
                                        .full()
                                        .on_click(cx.listener(|this, _, _, cx| {
                                            this.mod_details = None;
                                            cx.notify();
                                        }))
                                        .into_any(),
                                ),
                        ),
                ),
        )
        .into_any_element()
}
