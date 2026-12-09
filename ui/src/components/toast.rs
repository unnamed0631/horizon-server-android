use std::time::Instant;

use gpui::{div, prelude::*, px, IntoElement};

use crate::theme;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ToastKind {
    Info,
    Done,
    Error,
}

#[derive(Debug, Clone)]
pub struct Toast {
    pub text: String,
    pub kind: ToastKind,
    pub until: Instant,
}

impl Toast {
    pub fn new(text: impl Into<String>, kind: ToastKind) -> Self {
        Self {
            text: text.into(),
            kind,
            until: Instant::now() + std::time::Duration::from_secs(3),
        }
    }

    pub fn expired(&self) -> bool {
        Instant::now() >= self.until
    }
}

pub fn toast_view(toast: &Toast) -> impl IntoElement {
    let color = match toast.kind {
        ToastKind::Info => theme::SURFACE_2,
        ToastKind::Done => theme::OK,
        ToastKind::Error => theme::BAD,
    };
    div()
        .w_full()
        .min_h(px(theme::TOUCH))
        .px_4()
        .py_3()
        .flex()
        .items_center()
        .rounded(px(14.0))
        .bg(theme::color(theme::SURFACE_2))
        .border_1()
        .border_color(theme::color(color))
        .text_sm()
        .text_color(theme::color(theme::TEXT))
        .child(toast.text.clone())
}
