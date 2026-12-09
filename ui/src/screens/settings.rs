use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::format;
use horizon_core::nav::Route;
use horizon_core::servers::setup_note;

use crate::app::HorizonApp;
use crate::components::{button, card, main_nav, section_label, top_bar, ButtonKind, MainTab};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let mode = theme::mode();
    let appearance = card()
        .child(section_label("APPEARANCE"))
        .child(
            div()
                .flex()
                .flex_row()
                .gap_2()
                .child(
                    button(
                        "theme-horizon",
                        "Horizon",
                        if mode == theme::THEME_HORIZON {
                            ButtonKind::Primary
                        } else {
                            ButtonKind::Secondary
                        },
                    )
                    .on_click(cx.listener(|this, _, window, cx| {
                        theme::set_mode(theme::THEME_HORIZON);
                        this.run_action(
                            "setTheme",
                            serde_json::json!({ "mode": theme::THEME_HORIZON }),
                            window,
                            cx,
                        );
                        cx.notify();
                    }))
                    .into_any(),
                )
                .child(
                    button(
                        "theme-oled",
                        "OLED black",
                        if mode == theme::THEME_OLED {
                            ButtonKind::Primary
                        } else {
                            ButtonKind::Secondary
                        },
                    )
                    .on_click(cx.listener(|this, _, window, cx| {
                        theme::set_mode(theme::THEME_OLED);
                        this.run_action(
                            "setTheme",
                            serde_json::json!({ "mode": theme::THEME_OLED }),
                            window,
                            cx,
                        );
                        cx.notify();
                    }))
                    .into_any(),
                ),
        );

    let game_files = setup_card(app, cx);

    let version = app.app_state.selected_version.clone();
    let installed = app.app_state.installed;
    let about = card()
        .child(section_label("ABOUT"))
        .child(info_row("Horizon Server", app.app_state.version.clone()))
        .child(info_row(
            "Server files",
            if installed {
                version
            } else if app.app_state.installing {
                "Downloading".to_string()
            } else {
                "Not installed".to_string()
            },
        ))
        .child(info_row(
            "This phone",
            format!(
                "{} total, {} free",
                format::bytes(app.app_state.device_total_bytes),
                format::bytes(app.app_state.device_free_bytes)
            ),
        ))
        .when(!app.app_state.lan_address.is_empty(), |d| {
            d.child(info_row("LAN address", app.app_state.lan_address.clone()))
        });

    let body = div()
        .id("settings-scroll")
        .flex_1()
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt_2()
        .pb_6()
        .child(appearance)
        .child(game_files)
        .child(about);

    let nav_entity = cx.entity().downgrade();
    let add_entity = cx.entity().downgrade();
    let nav = main_nav(
        MainTab::Settings,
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

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar("Settings", "", theme::MUTED, None, None))
        .child(body)
        .child(nav)
        .into_any_element()
}

fn info_row(label: &'static str, value: String) -> AnyElement {
    div()
        .flex()
        .flex_row()
        .items_center()
        .gap_3()
        .child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child(label),
        )
        .child(div().flex_1())
        .child(
            div()
                .text_sm()
                .font_family(theme::MONO)
                .text_color(theme::color(theme::TEXT))
                .child(value),
        )
        .into_any_element()
}

fn setup_card(app: &mut HorizonApp, cx: &mut gpui::Context<HorizonApp>) -> AnyElement {
    let note = setup_note(&app.app_state);
    let installing = app.app_state.installing;
    let version = app.app_state.selected_version.clone();
    let mut card = card().child(section_label("GAME FILES")).child(
        div()
            .text_size(px(18.0))
            .font_family(theme::DISPLAY)
            .font_weight(gpui::FontWeight::SEMIBOLD)
            .child(if installing {
                "Downloading"
            } else if app.app_state.installed {
                "Installed"
            } else {
                "Not installed"
            }),
    );

    if !note.is_empty() {
        card = card.child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child(note),
        );
    }

    if !installing && !app.app_state.installed && !app.app_state.versions.is_empty() {
        let mut versions = div().flex().flex_row().gap_2();
        let selected = app.app_state.selected_version.clone();
        for entry in app.app_state.versions.clone() {
            let id = entry.id.clone();
            let active = entry.id == selected;
            versions = versions.child(
                button(
                    format!("version-{}", entry.id),
                    entry.label,
                    if active {
                        ButtonKind::Primary
                    } else {
                        ButtonKind::Secondary
                    },
                )
                .on_click(cx.listener(move |this, _, window, cx| {
                    this.run_action(
                        "selectVersion",
                        serde_json::json!({ "version": id.clone() }),
                        window,
                        cx,
                    );
                }))
                .into_any(),
            );
        }
        card = card.child(versions);
    }

    if installing {
        let progress = app.app_state.setup_progress;
        card = card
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
                button("cancel-setup", "Cancel", ButtonKind::Danger)
                    .on_click(cx.listener(|this, _, window, cx| {
                        this.run_action("cancelSetup", serde_json::json!({}), window, cx);
                    }))
                    .into_any(),
            );
    } else if app.app_state.installed {
        card = card
            .child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::MUTED))
                    .child(format!(
                        "{version} · {} free",
                        format::bytes(app.app_state.device_free_bytes)
                    )),
            )
            .child(
                button("download-again", "Download again", ButtonKind::Secondary)
                    .disabled(app.app_state.any_server_running)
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
    } else {
        card = card
            .child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::MUTED))
                    .child(format!(
                        "Version {version}, {} download",
                        format::bytes(
                            app.app_state
                                .versions
                                .iter()
                                .find(|entry| entry.id == version)
                                .map(|entry| entry.download_bytes)
                                .unwrap_or(0)
                        )
                    )),
            )
            .child(
                button("download-files", "Download game files", ButtonKind::Primary)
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
    }

    if !app.app_state.setup_error.is_empty() {
        card = card
            .child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::BAD_TEXT))
                    .child(app.app_state.setup_error.clone()),
            )
            .child(
                button("retry-setup", "Retry", ButtonKind::Secondary)
                    .on_click(cx.listener(|this, _, window, cx| {
                        this.run_action("retrySetup", serde_json::json!({}), window, cx);
                    }))
                    .into_any(),
            );
    }

    card.into_any_element()
}
