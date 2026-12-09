use gpui::{div, prelude::*, px, Div};

use crate::theme;

pub fn card() -> Div {
    div()
        .w_full()
        .flex()
        .flex_col()
        .gap(px(14.0))
        .p(px(18.0))
        .rounded(px(theme::RADIUS))
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.9))
}

pub fn inset() -> Div {
    div()
        .w_full()
        .flex()
        .flex_col()
        .gap_2()
        .p_3()
        .rounded(px(14.0))
        .bg(theme::color(theme::SURFACE_2))
}
