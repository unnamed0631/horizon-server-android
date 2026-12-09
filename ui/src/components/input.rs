use std::cell::RefCell;

use gpui_mobile::components::material::{MaterialTheme, TextField};

use crate::theme;

thread_local! {
    static PENDING: RefCell<Vec<String>> = const { RefCell::new(Vec::new()) };
    static TAPPED: std::cell::Cell<Option<crate::app::FieldId>> = const { std::cell::Cell::new(None) };
    static TOUCH_STARTED: std::cell::Cell<bool> = const { std::cell::Cell::new(false) };
}

pub fn request_focus(field: crate::app::FieldId) {
    TAPPED.with(|tapped| tapped.set(Some(field)));
    gpui_mobile::TEXT_INPUT_DIRTY.store(true, std::sync::atomic::Ordering::Release);
}

pub fn take_tapped() -> Option<crate::app::FieldId> {
    TAPPED.with(|tapped| tapped.take())
}

pub fn mark_touch_started() {
    TOUCH_STARTED.with(|started| started.set(true));
}

pub fn take_touch_started() -> bool {
    TOUCH_STARTED.with(|started| started.replace(false))
}

pub fn install_text_callback() {
    gpui_mobile::set_text_input_callback(Some(Box::new(|text: &str| {
        PENDING.with(|pending| pending.borrow_mut().push(text.to_string()));
        gpui_mobile::TEXT_INPUT_DIRTY.store(true, std::sync::atomic::Ordering::Release);
    })));
}

pub fn drain_pending() -> Vec<String> {
    PENDING.with(|pending| pending.borrow_mut().drain(..).collect())
}

pub fn apply_text(field: &mut TextField, events: Vec<String>) {
    let backspaces = events
        .iter()
        .filter(|event| event.as_str() == "\x08")
        .count();
    if backspaces >= 6 {
        field.text.clear();
        field.cursor = 0;
        field.selection = None;
        return;
    }
    for event in events {
        match event.as_str() {
            "\x08" => field.delete_at_cursor(),
            "\x1b[D" => field.move_cursor_left(),
            "\x1b[C" => field.move_cursor_right(),
            "\x1b[H" => field.move_cursor_to_start(),
            "\x1b[F" => field.move_cursor_to_end(),
            other => field.insert_at_cursor(other),
        }
    }
}

pub fn material_theme() -> MaterialTheme {
    MaterialTheme {
        primary: theme::ACCENT,
        on_primary: theme::ON_ACCENT,
        primary_container: theme::SURFACE_2,
        on_primary_container: theme::TEXT,
        secondary: theme::PAUSED,
        on_secondary: theme::ON_ACCENT,
        secondary_container: theme::SURFACE_2,
        on_secondary_container: theme::TEXT,
        tertiary: theme::WARN,
        on_tertiary: theme::ON_ACCENT,
        tertiary_container: theme::SURFACE_2,
        on_tertiary_container: theme::TEXT,
        error: theme::BAD,
        on_error: theme::TEXT,
        error_container: theme::SURFACE_2,
        on_error_container: theme::TEXT,
        surface: theme::INPUT,
        on_surface: theme::TEXT,
        on_surface_variant: theme::MUTED,
        surface_container_lowest: theme::INPUT,
        surface_container_low: theme::INPUT,
        surface_container: theme::SURFACE,
        surface_container_high: theme::SURFACE_2,
        surface_container_highest: theme::SURFACE_2,
        surface_dim: theme::BG,
        surface_bright: theme::SURFACE_2,
        inverse_surface: theme::TEXT,
        inverse_on_surface: theme::BG,
        inverse_primary: theme::ACCENT,
        outline: theme::BORDER,
        outline_variant: theme::BORDER,
        scrim: 0x000000,
        shadow: 0x000000,
        is_dark: true,
    }
}

/// A borderless variant for fields already inside a rounded shell.
pub fn search_theme() -> MaterialTheme {
    MaterialTheme {
        surface: theme::SURFACE,
        outline: theme::SURFACE,
        outline_variant: theme::SURFACE,
        ..material_theme()
    }
}
