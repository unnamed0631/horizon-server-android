use gpui::{div, prelude::*, px, AnyElement, IntoElement, SharedString};

use crate::theme;

pub fn empty_state(
    title: &'static str,
    body: &'static str,
    action: Option<AnyElement>,
) -> impl IntoElement {
    div()
        .w_full()
        .flex()
        .flex_col()
        .items_center()
        .gap_3()
        .p_6()
        .rounded(px(theme::RADIUS))
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.9))
        .child(
            div()
                .text_lg()
                .font_family(theme::DISPLAY)
                .text_color(theme::color(theme::TEXT))
                .child(title),
        )
        .child(
            div()
                .text_sm()
                .text_center()
                .text_color(theme::color(theme::MUTED))
                .child(body),
        )
        .when_some(action, |d, action| d.child(action))
}

pub fn section_label(text: impl Into<SharedString>) -> impl IntoElement {
    div()
        .text_size(px(11.0))
        .font_weight(gpui::FontWeight::MEDIUM)
        .text_color(theme::color(theme::MUTED))
        .child(text.into())
}
