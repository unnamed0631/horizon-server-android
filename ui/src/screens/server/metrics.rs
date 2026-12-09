use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::{format, status};

use crate::app::HorizonApp;
use crate::components::{card, section_label};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    _slug: &str,
    _window: &mut Window,
    _cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let server = app.server.clone().unwrap_or_default();
    let metrics = app.metrics.clone().unwrap_or_default();
    const CHART_SAMPLES: usize = 60;
    let visible = &metrics.samples
        [metrics.samples.len().saturating_sub(CHART_SAMPLES)..];
    let latest = visible.last().cloned().unwrap_or_default();
    let up = status::is_up(&server.state);

    let summary = card()
        .child(section_label("LIVE"))
        .child(
            div()
                .flex()
                .flex_row()
                .child(metric("TPS", status::metric(latest.tps, "")))
                .child(metric("MSPT", status::metric(latest.mspt, "")))
                .child(metric("Players", status::whole_metric(latest.players))),
        )
        .child(
            div()
                .flex()
                .flex_row()
                .child(metric("Engine RAM", format::bytes(latest.rss)))
                .child(metric("CPU", status::metric(latest.cpu, "%")))
                .child(metric("P95", status::metric(latest.mspt_p95, ""))),
        );

    let tps: Vec<_> = visible.iter().map(|sample| sample.tps).collect();
    let mspt: Vec<_> = visible.iter().map(|sample| sample.mspt).collect();
    let players: Vec<_> = visible.iter().map(|sample| sample.players).collect();
    let ram: Vec<_> = visible
        .iter()
        .map(|sample| Some(sample.rss as f64 / 1_048_576.0))
        .collect();
    let cpu: Vec<_> = visible.iter().map(|sample| sample.cpu).collect();
    let charts = div()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .child(crate::components::chart_card(
            "chart-tps",
            "TPS",
            tps,
            20.0,
            theme::OK,
        ))
        .child(crate::components::chart_card(
            "chart-mspt",
            "Tick time (ms)",
            mspt,
            50.0,
            theme::ACCENT,
        ))
        .child(crate::components::chart_card(
            "chart-players",
            "Players",
            players,
            20.0,
            theme::PAUSED,
        ))
        .child(crate::components::chart_card(
            "chart-ram",
            "Engine RAM (MB)",
            ram,
            server.memory_limit_mb.max(512) as f64,
            theme::WARN,
        ))
        .child(crate::components::chart_card(
            "chart-cpu",
            "CPU (%)",
            cpu,
            100.0,
            theme::BAD,
        ));

    let storage = app.storage.clone().unwrap_or_default();
    let storage_card = card().child(section_label("STORAGE")).child(
        div()
            .text_sm()
            .text_color(theme::color(theme::MUTED))
            .child(format!(
                "Game {} · Worlds {} · Backups {} · Logs {} · Other {} · Free {}",
                format::bytes(storage.game_bytes),
                format::bytes(storage.world_bytes),
                format::bytes(storage.backups_bytes),
                format::bytes(storage.logs_bytes),
                format::bytes(storage.other_bytes),
                format::bytes(storage.free_bytes),
            )),
    );

    let note = if up {
        card().child(section_label("SAMPLES")).child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child(format!(
                    "Showing the last {} of {} samples over {} seconds.",
                    visible.len(),
                    metrics.samples.len(),
                    metrics.window_seconds
                )),
        )
    } else {
        card()
            .child(section_label("METRICS ARRIVE WITH THE SERVER"))
            .child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::MUTED))
                    .child("Start the server to collect metrics."),
            )
    };

    div()
        .id("metrics-scroll")
        .flex_1()
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pb_6()
        .child(summary)
        .child(charts)
        .child(note)
        .child(storage_card)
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
        .child(div().text_base().font_family(theme::MONO).child(value))
        .into_any_element()
}
