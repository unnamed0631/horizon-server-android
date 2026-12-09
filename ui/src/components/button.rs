use gpui::{
    div, prelude::*, px, AnyElement, ElementId, Hsla, IntoElement, SharedString, Window,
};

use crate::components::icons::{icon, Icon};
use crate::theme;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ButtonKind {
    Primary,
    Secondary,
    Ghost,
    Danger,
}

type ClickHandler = Box<dyn Fn(&gpui::ClickEvent, &mut Window, &mut gpui::App) + 'static>;

pub struct Button {
    id: ElementId,
    label: SharedString,
    kind: ButtonKind,
    icon: Option<Icon>,
    disabled: bool,
    compact: bool,
    full: bool,
    on_click: Option<ClickHandler>,
}

impl Button {
    pub fn new(id: impl Into<ElementId>, label: impl Into<SharedString>, kind: ButtonKind) -> Self {
        Self {
            id: id.into(),
            label: label.into(),
            kind,
            icon: None,
            disabled: false,
            compact: false,
            full: false,
            on_click: None,
        }
    }

    pub fn icon(mut self, icon: Icon) -> Self {
        self.icon = Some(icon);
        self
    }

    pub fn disabled(mut self, disabled: bool) -> Self {
        self.disabled = disabled;
        self
    }

    pub fn compact(mut self) -> Self {
        self.compact = true;
        self
    }

    pub fn full(mut self) -> Self {
        self.full = true;
        self
    }

    pub fn on_click(
        mut self,
        handler: impl Fn(&gpui::ClickEvent, &mut Window, &mut gpui::App) + 'static,
    ) -> Self {
        self.on_click = Some(Box::new(handler));
        self
    }

    pub fn into_any(self) -> AnyElement {
        self.into_any_element()
    }

    fn palette(&self) -> (Hsla, Hsla, Option<Hsla>) {
        match self.kind {
            ButtonKind::Primary => (
                theme::color(theme::ACCENT_SOFT),
                theme::color(theme::ACCENT),
                Some(theme::alpha(theme::ACCENT, 0.16)),
            ),
            ButtonKind::Secondary => (
                theme::alpha(theme::SURFACE_2, 0.55),
                theme::color(theme::TEXT),
                Some(theme::color(theme::BORDER)),
            ),
            ButtonKind::Ghost => (
                theme::alpha(theme::TEXT, 0.0),
                theme::color(theme::MUTED),
                None,
            ),
            ButtonKind::Danger => (
                theme::alpha(theme::BAD, 0.16),
                theme::color(theme::BAD_TEXT),
                Some(theme::alpha(theme::BAD, 0.3)),
            ),
        }
    }
}

impl IntoElement for Button {
    type Element = gpui::Stateful<gpui::Div>;

    fn into_element(self) -> Self::Element {
        let (bg, fg, border) = if self.disabled {
            (
                theme::alpha(theme::SURFACE_2, 0.55),
                theme::color(theme::MUTED),
                Some(theme::alpha(theme::BORDER, 0.55)),
            )
        } else {
            self.palette()
        };
        let radius = match self.kind {
            ButtonKind::Ghost => px(10.0),
            _ if self.compact => px(12.0),
            _ => px(14.0),
        };
        let height = if self.compact { px(38.0) } else { px(theme::TOUCH) };
        let padding = if self.compact { px(12.0) } else { px(16.0) };
        let mut element = div()
            .id(self.id)
            .h(height)
            .min_w(if self.compact { px(38.0) } else { px(theme::TOUCH) })
            .when(self.full, |d| d.w_full())
            .px(padding)
            .flex()
            .items_center()
            .justify_center()
            .gap(px(8.0))
            .rounded(radius)
            .bg(bg)
            .text_color(fg)
            .text_sm()
            .font_weight(gpui::FontWeight::MEDIUM)
            .when_some(border, |d, border| d.border_1().border_color(border))
            .active(|style| style.opacity(0.75))
            .when_some(self.icon, |d, icon_kind| {
                d.child(icon(icon_kind, fg, icon_kind.default_size()))
            })
            .child(self.label);

        if !self.disabled {
            if let Some(handler) = self.on_click {
                element = element.on_click(handler);
            }
        }
        element
    }
}

pub fn button(
    id: impl Into<ElementId>,
    label: impl Into<SharedString>,
    kind: ButtonKind,
) -> Button {
    Button::new(id, label, kind)
}
