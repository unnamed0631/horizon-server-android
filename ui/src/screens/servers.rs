use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::format;
use horizon_core::model::ServerCard;
use horizon_core::nav::{Route, ServerTab};
use horizon_core::servers::filtered_servers;
use horizon_core::status;

use crate::app::HorizonApp;
use crate::components::{
    button, card, empty_state, icon_button, section_label, server_icon, skeleton_card, ButtonKind,
    Icon, IconButtonTone,
};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let servers: Vec<ServerCard> = filtered_servers(&app.app_state, "", app.server_sort)
        .into_iter()
        .cloned()
        .collect();
    let wide = window.viewport_size().width.as_f32() >= 620.0;

    let list = list_body(app, servers.clone(), wide, window, cx);

    if wide {
        let detail = wide_detail(app, servers, window, cx);
        return div()
            .flex()
            .flex_col()
            .size_full()
            .child(home_header(app, cx))
            .child(
                div()
                    .flex_1()
                    .min_h(px(0.0))
                    .flex()
                    .flex_row()
                    .child(
                        div()
                            .w(px(380.0))
                            .h_full()
                            .flex_shrink_0()
                            .border_r_1()
                            .border_color(theme::alpha(theme::BORDER, 0.55))
                            .child(list),
                    )
                    .child(
                        div()
                            .flex_1()
                            .min_w(px(0.0))
                            .p(px(theme::MARGIN))
                            .child(detail),
                    ),
            )
            .into_any_element();
    }

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(home_header(app, cx))
        .child(list)
        .into_any_element()
}

fn home_header(_app: &mut HorizonApp, _cx: &mut gpui::Context<HorizonApp>) -> AnyElement {
    div()
        .w_full()
        .flex_shrink_0()
        .px(px(theme::MARGIN))
        .pt(px(18.0))
        .pb(px(16.0))
        .flex()
        .flex_row()
        .items_center()
        .child(
            div()
                .flex_1()
                .min_w(px(0.0))
                .text_size(px(30.0))
                .font_family(theme::DISPLAY)
                .font_weight(gpui::FontWeight::SEMIBOLD)
                .text_color(theme::color(theme::ACCENT))
                .truncate()
                .child("horizon"),
        )
        .into_any_element()
}

fn list_body(
    app: &mut HorizonApp,
    servers: Vec<ServerCard>,
    wide: bool,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let mut body = div()
        .id("servers-scroll")
        .flex_1()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt_1()
        .pb(px(24.0));

    if app.loaded && !app.app_state.installed {
        let installing = app.app_state.installing;
        let version = app.app_state.selected_version.clone();
        let download_bytes = app
            .app_state
            .versions
            .iter()
            .find(|entry| entry.id == version)
            .map(|entry| entry.download_bytes)
            .unwrap_or(0);
        let mut setup = card()
            .child(section_label("GAME FILES"))
            .child(
                div()
                    .text_size(px(18.0))
                    .font_family(theme::DISPLAY)
                    .font_weight(gpui::FontWeight::SEMIBOLD)
                    .child(if installing {
                        "Downloading".to_string()
                    } else {
                        "Not installed".to_string()
                    }),
            )
            .child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::MUTED))
                    .child(if installing {
                        app.app_state.setup_status.clone()
                    } else {
                        format!(
                            "Version {version}, {} download. One copy is shared by every server.",
                            format::bytes(download_bytes)
                        )
                    }),
            );
        if installing {
            let progress = app.app_state.setup_progress;
            setup = setup
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::WARN_TEXT))
                        .child(if progress >= 0 {
                            format!("{progress}%")
                        } else {
                            "Working".to_string()
                        }),
                )
                .child(
                    button("servers-cancel-setup", "Cancel", ButtonKind::Danger)
                        .full()
                        .on_click(cx.listener(|this, _, window, cx| {
                            this.run_action("cancelSetup", serde_json::json!({}), window, cx);
                        }))
                        .into_any(),
                );
        } else {
            setup = setup.child(
                button(
                    "servers-download-files",
                    "Download game files",
                    ButtonKind::Primary,
                )
                .full()
                .disabled(app.busy.contains("downloadGameFiles"))
                .on_click(cx.listener(|this, _, window, cx| {
                    let version = this.app_state.selected_version.clone();
                    this.run_action(
                        "downloadGameFiles",
                        serde_json::json!({ "version": version }),
                        window,
                        cx,
                    );
                }))
                .into_any(),
            );
            if !app.app_state.setup_error.is_empty() {
                setup = setup
                    .child(
                        div()
                            .text_sm()
                            .text_color(theme::color(theme::BAD_TEXT))
                            .child(app.app_state.setup_error.clone()),
                    )
                    .child(
                        button("servers-retry-setup", "Retry", ButtonKind::Secondary)
                            .full()
                            .on_click(cx.listener(|this, _, window, cx| {
                                this.run_action("retrySetup", serde_json::json!({}), window, cx);
                            }))
                            .into_any(),
                    );
            }
        }
        body = body.child(setup);
    }

    if !app.loaded {
        body = body.child(skeleton_card()).child(skeleton_card());
    } else {
        if servers.is_empty() && !app.app_state.installing && app.app_state.installed {
            body = body.child(empty_state(
                "No servers yet",
                "Create one to start playing.",
                Some(
                    button("empty-create", "Create a server", ButtonKind::Primary)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.go(Route::NewServer, cx);
                        }))
                        .into_any(),
                ),
            ));
        }

        for card_state in servers {
            body = body.child(server_card(app, &card_state, wide, window, cx));
        }
    }

    body.into_any_element()
}

fn server_card(
    app: &mut HorizonApp,
    state: &ServerCard,
    wide: bool,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let open_slug = state.slug.clone();
    let config_slug = state.slug.clone();
    let files_slug = state.slug.clone();
    let mods_slug = state.slug.clone();
    let start_slug = state.slug.clone();
    let stop_slug = state.slug.clone();
    let busy = app.busy.contains("start") || app.busy.contains("stop");
    let can_stop = status::can_stop(&state.state);
    let can_start = status::can_start(&state.state);

    let primary = if can_stop {
        button(
            format!("server-stop-{}", state.slug),
            if busy { "Working" } else { "Stop" },
            ButtonKind::Danger,
        )
        .icon(Icon::Stop)
        .full()
        .disabled(busy)
        .on_click(cx.listener(move |this, _, window, cx| {
            cx.stop_propagation();
            this.run_action(
                "stop",
                serde_json::json!({ "slug": stop_slug.clone() }),
                window,
                cx,
            );
        }))
        .into_any()
    } else {
        button(
            format!("server-start-{}", state.slug),
            if busy { "Working" } else { "Start" },
            ButtonKind::Primary,
        )
        .icon(Icon::Play)
        .full()
        .disabled(busy || !can_start)
        .on_click(cx.listener(move |this, _, window, cx| {
            cx.stop_propagation();
            this.run_action(
                "start",
                serde_json::json!({ "slug": start_slug.clone() }),
                window,
                cx,
            );
        }))
        .into_any()
    };

    let label = status::label(&state.state).to_uppercase();
    let version = app.app_state.selected_version.clone();
    let meta = if version.is_empty() {
        format!("Max {} players", state.max_players)
    } else {
        format!("Horizon {version} · Max {} players", state.max_players)
    };

    card()
        .id(state.slug.clone())
        .active(|style| style.opacity(0.94))
        .on_click(cx.listener(move |this, _, _, cx| {
            this.selected_server = Some(open_slug.clone());
            if !wide {
                this.go(
                    Route::Server {
                        slug: open_slug.clone(),
                        tab: ServerTab::Overview,
                    },
                    cx,
                );
            }
            cx.notify();
        }))
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap_2()
                .child(
                    div()
                        .size(px(9.0))
                        .rounded_full()
                        .bg(theme::color(theme::state_tone(&state.state))),
                )
                .child(
                    div()
                        .text_size(px(11.0))
                        .font_weight(gpui::FontWeight::MEDIUM)
                        .text_color(theme::color(theme::state_text_tone(&state.state)))
                        .child(label),
                ),
        )
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap(px(14.0))
                .child(server_icon(&state.slug, &state.name))
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .flex_1()
                        .min_w(px(0.0))
                        .gap(px(4.0))
                        .child(
                            div()
                                .text_size(px(21.0))
                                .font_family(theme::DISPLAY)
                                .font_weight(gpui::FontWeight::SEMIBOLD)
                                .text_color(theme::color(theme::TEXT))
                                .truncate()
                                .child(state.name.clone()),
                        )
                        .child(
                            div()
                                .text_size(px(13.0))
                                .text_color(theme::color(theme::MUTED))
                                .truncate()
                                .child(meta),
                        ),
                ),
        )
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap(px(10.0))
                .child(div().flex_1().min_w(px(0.0)).child(primary))
                .child(
                    icon_button(
                        format!("server-files-{}", state.slug),
                        Icon::Folder,
                        IconButtonTone::Outline,
                    )
                    .aria_label("Files")
                    .on_click(cx.listener(move |this, _, _, cx| {
                        cx.stop_propagation();
                        this.go(
                            Route::Files {
                                slug: files_slug.clone(),
                            },
                            cx,
                        );
                    })),
                )
                .child(
                    icon_button(
                        format!("server-options-{}", state.slug),
                        Icon::Settings,
                        IconButtonTone::Outline,
                    )
                    .aria_label("Server options")
                    .on_click(cx.listener(move |this, _, _, cx| {
                        cx.stop_propagation();
                        this.go(
                            Route::Config {
                                slug: config_slug.clone(),
                                return_tab: ServerTab::Overview,
                            },
                            cx,
                        );
                    })),
                )
                .child(
                    icon_button(
                        format!("server-mods-{}", state.slug),
                        Icon::Kebab,
                        IconButtonTone::Outline,
                    )
                    .aria_label("Mods")
                    .on_click(cx.listener(move |this, _, _, cx| {
                        cx.stop_propagation();
                        this.go(
                            Route::Mods {
                                slug: mods_slug.clone(),
                            },
                            cx,
                        );
                    })),
                ),
        )
        .into_any_element()
}

fn wide_detail(
    app: &mut HorizonApp,
    servers: Vec<ServerCard>,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let selected = app
        .selected_server
        .clone()
        .or_else(|| servers.first().map(|server| server.slug.clone()));
    let Some(slug) = selected else {
        return empty_state("Select a server", "Choose a server from the list.", None)
            .into_any_element();
    };
    let Some(state) = servers.iter().find(|server| server.slug == slug).cloned() else {
        return empty_state(
            "Server not found",
            "Pick another server from the list.",
            None,
        )
        .into_any_element();
    };

    let open_slug = state.slug.clone();
    let config_slug = state.slug.clone();
    let start_slug = state.slug.clone();
    let stop_slug = state.slug.clone();
    let address = if app.app_state.lan_address.is_empty() {
        format!("127.0.0.1:{}", state.port)
    } else {
        format!("{}:{}", app.app_state.lan_address, state.port)
    };
    let busy = app.busy.contains("start") || app.busy.contains("stop");
    let can_stop = status::can_stop(&state.state);
    let can_start = status::can_start(&state.state);
    let primary = if can_stop {
        button("wide-stop", "Stop", ButtonKind::Danger)
            .icon(Icon::Stop)
            .disabled(busy)
            .on_click(cx.listener(move |this, _, window, cx| {
                this.run_action(
                    "stop",
                    serde_json::json!({ "slug": stop_slug.clone() }),
                    window,
                    cx,
                );
            }))
            .into_any()
    } else {
        button("wide-start", "Start", ButtonKind::Primary)
            .icon(Icon::Play)
            .disabled(busy || !can_start)
            .on_click(cx.listener(move |this, _, window, cx| {
                this.run_action(
                    "start",
                    serde_json::json!({ "slug": start_slug.clone() }),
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
                .gap_3()
                .child(server_icon(&state.slug, &state.name))
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .flex_1()
                        .min_w(px(0.0))
                        .gap(px(4.0))
                        .child(
                            div()
                                .text_size(px(26.0))
                                .font_family(theme::DISPLAY)
                                .font_weight(gpui::FontWeight::SEMIBOLD)
                                .text_color(theme::color(theme::TEXT))
                                .truncate()
                                .child(state.name.clone()),
                        )
                        .child(
                            div()
                                .text_sm()
                                .text_color(theme::color(theme::state_text_tone(&state.state)))
                                .child(status::label(&state.state)),
                        ),
                ),
        )
        .child(
            div()
                .text_sm()
                .font_family(theme::MONO)
                .text_color(theme::color(theme::MUTED))
                .child(address),
        )
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap_3()
                .child(div().text_sm().text_color(theme::color(theme::TEXT)).child(
                    if state.players >= 0 {
                        format!("Players {} / {}", state.players, state.max_players)
                    } else {
                        "Players -".into()
                    },
                ))
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::MUTED))
                        .child(format!(
                            "{} of {}",
                            horizon_core::format::bytes(state.rss),
                            horizon_core::format::bytes(state.memory_limit_mb as u64 * 1_048_576)
                        )),
                ),
        )
        .child(
            div()
                .flex()
                .flex_row()
                .gap_2()
                .child(primary)
                .child(
                    button("wide-open", "Open", ButtonKind::Secondary)
                        .on_click(cx.listener(move |this, _, _, cx| {
                            this.go(
                                Route::Server {
                                    slug: open_slug.clone(),
                                    tab: ServerTab::Overview,
                                },
                                cx,
                            );
                        }))
                        .into_any(),
                )
                .child(
                    button("wide-options", "Options", ButtonKind::Secondary)
                        .on_click(cx.listener(move |this, _, _, cx| {
                            this.go(
                                Route::Config {
                                    slug: config_slug.clone(),
                                    return_tab: ServerTab::Overview,
                                },
                                cx,
                            );
                        }))
                        .into_any(),
                ),
        )
        .into_any_element()
}
