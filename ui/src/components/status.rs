use gpui::{div, prelude::*, px, IntoElement};

use crate::theme;

pub fn status_pill(state: &str) -> impl IntoElement {
    let tone = theme::state_tone(state);
    let text = theme::state_text_tone(state);
    div()
        .h(px(24.0))
        .px_2()
        .flex()
        .items_center()
        .rounded_full()
        .bg(theme::alpha(tone, 0.16))
        .text_color(theme::color(text))
        .text_xs()
        .font_weight(gpui::FontWeight::MEDIUM)
        .child(horizon_core::status::label(state))
}

pub fn dot(state: &str) -> impl IntoElement {
    div()
        .size(px(8.0))
        .rounded_full()
        .bg(theme::color(theme::state_tone(state)))
}
