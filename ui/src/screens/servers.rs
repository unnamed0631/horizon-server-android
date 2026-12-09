use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::model::ServerCard;
use horizon_core::nav::{Route, ServerTab};
use horizon_core::servers::filtered_servers;
use horizon_core::status;

use crate::app::HorizonApp;
use crate::components::{
    button, card, empty_state, icon_button, icons::icon, main_nav, server_icon, skeleton_card,
    ButtonKind, Icon, IconButtonTone, MainTab, ToastKind,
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

    let nav_entity = cx.entity().downgrade();
    let add_entity = cx.entity().downgrade();
    let nav = main_nav(
        MainTab::Servers,
        move |tab, _window, cx| {
            nav_entity
                .update(cx, |this, cx| this.switch_main_tab(tab, cx))
                .ok();
        },
        move |_window, cx| {
            add_entity
                .update(cx, |this, cx| this.go(Route::NewServer, cx))
                .ok();
        },
    );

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
                    .child(div().flex_1().min_w(px(0.0)).p(px(theme::MARGIN)).child(detail)),
            )
            .child(nav)
            .into_any_element();
    }

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(home_header(app, cx))
        .child(list)
        .child(nav)
        .into_any_element()
}

fn home_header(app: &mut HorizonApp, cx: &mut gpui::Context<HorizonApp>) -> AnyElement {
    let network = match app.app_state.network.as_str() {
        "lan" => "LAN",
        "vpn" => "VPN",
        _ => "Off",
    };
    let copy_address = app.app_state.lan_address.clone();
    let pill = div()
        .id("network-pill")
        .aria_label("Copy LAN address")
        .h(px(44.0))
        .px_3()
        .flex()
        .items_center()
        .gap_2()
        .rounded_full()
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.9))
        .active(|style| style.opacity(0.7))
        .child(icon(Icon::Globe, theme::color(theme::TEXT), 18.0))
        .child(
            div()
                .text_sm()
                .font_weight(gpui::FontWeight::MEDIUM)
                .text_color(theme::color(theme::TEXT))
                .child(network),
        )
        .child(icon(Icon::ChevronDown, theme::color(theme::MUTED), 16.0))
        .on_click(cx.listener(move |this, _, _, cx| {
            if !copy_address.is_empty() {
                cx.write_to_clipboard(gpui::ClipboardItem::new_string(copy_address.clone()));
                this.notify_toast("Address copied", ToastKind::Done);
            }
            let _ = gpui_mobile::packages::vibration::haptic_feedback(
                gpui_mobile::packages::vibration::HapticFeedback::Selection,
            );
            cx.refresh_windows();
        }));

    let discord = div()
        .id("discord")
        .aria_label("Discord")
        .size(px(48.0))
        .flex_none()
        .flex()
        .items_center()
        .justify_center()
        .rounded_full()
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.9))
        .active(|style| style.opacity(0.7))
        .child(icon(Icon::Discord, theme::color(theme::TEXT), 24.0))
        .on_click(cx.listener(|_this, _, _, _cx| {
            let _ = gpui_mobile::packages::vibration::haptic_feedback(
                gpui_mobile::packages::vibration::HapticFeedback::Selection,
            );
            let _ = gpui_mobile::packages::url_launcher::launch_url("https://discord.gg/playhorizon");
        }));

    div()
        .w_full()
        .flex_shrink_0()
        .px(px(theme::MARGIN))
        .pt(px(18.0))
        .pb(px(16.0))
        .flex()
        .flex_row()
        .items_center()
        .gap_3()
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
        .child(pill)
        .child(discord)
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
        .h_full()
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt_1()
        .pb(px(24.0));

    if !app.app_state.installed && !app.app_state.installing {
        body = body.child(
            card()
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::MUTED))
                        .child("Game files are not installed yet."),
                )
                .child(
                    button("servers-settings", "Open settings", ButtonKind::Secondary)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.switch_main(Route::Settings, cx);
                        }))
                        .into_any(),
                ),
        );
    }

    if !app.loaded {
        body = body
            .child(skeleton_card())
            .child(skeleton_card());
    } else {
        if servers.is_empty() && !app.app_state.installing {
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
        return empty_state("Server not found", "Pick another server from the list.", None)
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
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::TEXT))
                        .child(if state.players >= 0 {
                            format!("Players {} / {}", state.players, state.max_players)
                        } else {
                            "Players -".into()
                        }),
                )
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
