use gpui::{div, prelude::*, px, Div, ElementId, Stateful};

use crate::components::icons::{icon, Icon};
use crate::theme;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum IconButtonTone {
    Surface,
    Outline,
    Accent,
    AccentSoft,
    Ghost,
}

pub fn icon_button(id: impl Into<ElementId>, kind: Icon, tone: IconButtonTone) -> Stateful<Div> {
    let (bg, border, fg) = match tone {
        IconButtonTone::Surface => (
            theme::color(theme::SURFACE_2),
            Some(theme::color(theme::BORDER)),
            theme::color(theme::TEXT),
        ),
        IconButtonTone::Outline => (
            theme::alpha(theme::TEXT, 0.0),
            Some(theme::color(theme::BORDER)),
            theme::color(theme::TEXT),
        ),
        IconButtonTone::Accent => (
            theme::color(theme::ACCENT),
            None,
            theme::color(theme::ON_ACCENT),
        ),
        IconButtonTone::AccentSoft => (
            theme::alpha(theme::ACCENT, 0.14),
            Some(theme::alpha(theme::ACCENT, 0.3)),
            theme::color(theme::ACCENT),
        ),
        IconButtonTone::Ghost => (
            theme::alpha(theme::TEXT, 0.0),
            None,
            theme::color(theme::MUTED),
        ),
    };

    let aria = kind.label();
    div()
        .id(id)
        .aria_label(aria)
        .size(px(50.0))
        .flex_none()
        .flex()
        .items_center()
        .justify_center()
        .rounded(px(16.0))
        .bg(bg)
        .when_some(border, |d, border| d.border_1().border_color(border))
        .active(|style| style.opacity(0.72))
        .child(icon(kind, fg, kind.default_size()))
}

pub fn back_button(id: impl Into<ElementId>) -> Stateful<Div> {
    div()
        .id(id)
        .aria_label("Back")
        .size(px(42.0))
        .flex_none()
        .flex()
        .items_center()
        .justify_center()
        .rounded_full()
        .bg(theme::alpha(theme::TEXT, 0.05))
        .active(|style| style.opacity(0.62))
        .child(icon(Icon::ChevronLeft, theme::color(theme::TEXT), 22.0))
}

pub fn back_button_plain(id: impl Into<ElementId>) -> Stateful<Div> {
    div()
        .id(id)
        .aria_label("Back")
        .size(px(42.0))
        .flex_none()
        .flex()
        .items_center()
        .justify_center()
        .active(|style| style.opacity(0.6))
        .child(icon(Icon::ChevronLeft, theme::color(theme::TEXT), 22.0))
}
