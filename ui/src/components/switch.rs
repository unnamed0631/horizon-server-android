use gpui::{div, prelude::*, px, IntoElement};

use crate::theme;

/// A Discord-style switch. The caller supplies the click target.
pub fn switch(on: bool) -> impl IntoElement {
    let track = if on {
        theme::color(theme::ACCENT)
    } else {
        theme::color(theme::SURFACE_2)
    };
    let thumb = if on {
        theme::color(theme::ON_ACCENT)
    } else {
        theme::color(theme::MUTED)
    };
    div()
        .w(px(44.0))
        .h(px(26.0))
        .flex()
        .items_center()
        .px(px(3.0))
        .rounded_full()
        .bg(track)
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.55))
        .when(on, |d| d.justify_end())
        .when(!on, |d| d.justify_start())
        .child(div().size(px(20.0)).rounded_full().bg(thumb))
}
