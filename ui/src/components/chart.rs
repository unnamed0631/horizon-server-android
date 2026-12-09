use gpui::{div, prelude::*, px, IntoElement};

use crate::theme;

/// A compact bar chart. `None` is a gap; `max` is the top of the scale.
pub fn bar_chart(
    id: &'static str,
    values: &[Option<f64>],
    max: f64,
    color: u32,
    height: f32,
) -> impl IntoElement {
    let max = if max.is_finite() && max > 0.0 {
        max
    } else {
        1.0
    };
    let mut row = div()
        .id(id)
        .w_full()
        .h(px(height))
        .flex()
        .flex_row()
        .items_end()
        .gap(px(1.0));
    for value in values {
        let fraction = value
            .filter(|value| value.is_finite())
            .map(|value| (value / max).clamp(0.0, 1.0) as f32)
            .unwrap_or(0.0);
        row = row.child(
            div()
                .flex_1()
                .h(px((fraction * height).max(1.0)))
                .rounded_t(px(1.0))
                .bg(if fraction > 0.0 {
                    theme::color(color)
                } else {
                    theme::color(theme::SURFACE_2)
                }),
        );
    }
    row
}

pub fn chart_card(
    id: &'static str,
    title: &'static str,
    values: Vec<Option<f64>>,
    max: f64,
    color: u32,
) -> impl IntoElement {
    let last = values.last().copied().flatten();
    let label = last
        .filter(|value| value.is_finite())
        .map(|value| format!("{value:.1}"))
        .unwrap_or_else(|| "-".into());
    div()
        .w_full()
        .flex()
        .flex_col()
        .gap_2()
        .p_3()
        .rounded(px(theme::RADIUS))
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::color(theme::BORDER))
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .child(
                    div()
                        .flex_1()
                        .text_xs()
                        .text_color(theme::color(theme::MUTED))
                        .child(title),
                )
                .child(
                    div()
                        .text_sm()
                        .font_family(theme::MONO)
                        .text_color(theme::color(theme::TEXT))
                        .child(label),
                ),
        )
        .child(bar_chart(id, &values, max, color, 56.0))
}
