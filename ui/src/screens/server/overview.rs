use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::model::ServerState;
use horizon_core::nav::Route;
use horizon_core::{format, status};

use crate::app::HorizonApp;
use crate::components::{button, card, section_label, ButtonKind};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    server: &ServerState,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let slug = server.slug.clone();
    let detail = status::detail_line(server);
    let address = if app.app_state.lan_address.is_empty() {
        format!("127.0.0.1:{}", server.port)
    } else {
        format!("{}:{}", app.app_state.lan_address, server.port)
    };

    let mut status_card = card()
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap_3()
                .child(crate::components::dot(&server.state))
                .child(
                    div()
                        .flex()
                        .flex_col()
                        .flex_1()
                        .child(
                            div()
                                .text_base()
                                .font_family(theme::DISPLAY)
                                .child(if detail.is_empty() {
                                    status::label(&server.state).to_string()
                                } else {
                                    detail.clone()
                                }),
                        ),
                ),
        )
        .child(
            div()
                .text_xs()
                .font_family(theme::MONO)
                .text_color(theme::color(theme::MUTED))
                .child(address),
        )
        .child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child(if server.players >= 0 {
                    format!("Players {} / {}", server.players, server.max_players)
                } else {
                    "Players -".into()
                }),
        );

    let metrics = card()
        .child(section_label("STATS"))
        .child(
            div()
                .flex()
                .flex_row()
                .child(metric("TPS", status::metric(server.tps, "")))
                .child(metric("CPU", status::metric(server.cpu, "%")))
                .child(metric("RAM", format::bytes(server.rss))),
        )
        .child(memory_bar(server, app.app_state.device_free_bytes))
        .child(
            div()
                .flex()
                .flex_row()
                .child(metric("Uptime", format_uptime(server.uptime_seconds)))
                .child(metric(
                    "Chunks",
                    status::whole_metric(Some(server.chunks as f64)),
                ))
                .child(metric("MSPT", status::metric(server.mspt_avg, ""))),
        )
        .when_some(status::idle_line(server), |d, line| {
            d.child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::WARN))
                    .child(line),
            )
        });

    let start_slug = slug.clone();
    let stop_slug = slug.clone();
    let restart_slug = slug.clone();
    let files_slug = slug.clone();
    let mods_slug = slug.clone();
    let primary = if status::can_stop(&server.state) {
        button("primary-stop", "Stop", ButtonKind::Danger)
            .disabled(app.busy.contains("stop"))
            .on_click(cx.listener(move |this, _, window, cx| {
                let slug = stop_slug.clone();
                this.run_action("stop", serde_json::json!({ "slug": slug }), window, cx);
            }))
            .into_any()
    } else {
        button(
            "primary-start",
            if server.state == "INSTALLING" {
                "Installing"
            } else {
                "Start"
            },
            ButtonKind::Primary,
        )
        .disabled(
            server.state == "INSTALLING"
                || server.state == "STOPPING"
                || app.busy.contains("start"),
        )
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

    let actions = div()
        .flex()
        .flex_col()
        .gap_2()
        .child(primary)
        .child(
            div()
            .flex()
            .flex_row()
            .gap_2()
            .child(
                button("restart", "Restart", ButtonKind::Secondary)
                    .disabled(!status::can_restart(&server.state))
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.run_action(
                            "restart",
                            serde_json::json!({ "slug": restart_slug.clone() }),
                            window,
                            cx,
                        );
                    }))
                    .into_any(),
            )
            .child(
                button("files", "Files", ButtonKind::Secondary)
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.go(
                            Route::Files {
                                slug: files_slug.clone(),
                            },
                            cx,
                        );
                    }))
                    .into_any(),
            )
            .child(
                button("mods", "Mods", ButtonKind::Secondary)
                    .on_click(cx.listener(move |this, _, _, cx| {
                        this.go(
                            Route::Mods {
                                slug: mods_slug.clone(),
                            },
                            cx,
                        );
                    }))
                    .into_any(),
            ),
    );

    status_card = status_card.child(actions);

    div()
        .id("overview-scroll")
        .flex_1()
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pb_6()
        .child(status_card)
        .child(metrics)
        .into_any_element()
}

fn metric(label: &'static str, value: String) -> AnyElement {
    div()
        .flex()
        .flex_col()
        .flex_1()
        .gap_1()
        .child(
            div()
                .text_xs()
                .text_color(theme::color(theme::MUTED))
                .child(label),
        )
        .child(
            div()
                .text_base()
                .font_family(theme::MONO)
                .text_color(theme::color(theme::TEXT))
                .child(value),
        )
        .into_any_element()
}

fn memory_bar(server: &ServerState, free_bytes: u64) -> AnyElement {
    let limit = (server.memory_limit_mb.max(1) as f64) * 1_048_576.0;
    let fraction = (server.rss as f64 / limit).clamp(0.0, 1.0) as f32;
    let tone = if fraction > 0.9 {
        theme::BAD
    } else {
        theme::ACCENT
    };
    div()
        .flex()
        .flex_col()
        .gap_1()
        .child(
            div()
                .w_full()
                .h(px(8.0))
                .rounded_full()
                .bg(theme::color(theme::SURFACE_2))
                .child(
                    div()
                        .h_full()
                        .w(gpui::relative(fraction))
                        .rounded_full()
                        .bg(theme::color(tone)),
                ),
        )
        .child(
            div()
                .text_xs()
                .text_color(theme::color(theme::MUTED))
                .child(format!("{} free", format::bytes(free_bytes))),
        )
        .into_any_element()
}

fn format_uptime(seconds: u64) -> String {
    let hours = seconds / 3600;
    let minutes = (seconds % 3600) / 60;
    if hours > 0 {
        format!("{hours}h {minutes:02}m")
    } else {
        format!("{minutes}m")
    }
}
