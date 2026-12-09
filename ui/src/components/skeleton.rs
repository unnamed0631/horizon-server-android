use gpui::{div, prelude::*, px, IntoElement};

use crate::theme;

fn line(width: f32, height: f32) -> impl IntoElement {
    div()
        .w(px(width))
        .h(px(height))
        .rounded(px(4.0))
        .bg(theme::alpha(theme::MUTED, 0.14))
}

pub fn skeleton_card() -> impl IntoElement {
    div()
        .w_full()
        .flex()
        .flex_col()
        .gap_3()
        .p_4()
        .rounded(px(theme::RADIUS))
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.4))
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap_3()
                .child(line(10.0, 10.0))
                .child(line(140.0, 16.0)),
        )
        .child(line(180.0, 10.0))
        .child(line(220.0, 10.0))
}
