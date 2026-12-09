use gpui::{div, prelude::*, px, AnyElement, IntoElement};

use crate::theme;

pub fn server_icon(slug: &str, name: &str) -> AnyElement {
    const PALETTE: [(u32, u32); 6] = [
        (0x4A78DE, 0x223E86),
        (0x7F58D6, 0x412C80),
        (0x318F7C, 0x174B43),
        (0xC07A35, 0x6B3F18),
        (0x4E9E54, 0x1F5324),
        (0xB75454, 0x5C2424),
    ];
    let seed = slug
        .bytes()
        .fold(0u32, |acc, byte| acc.wrapping_mul(31).wrapping_add(byte as u32));
    let (top, bottom) = PALETTE[seed as usize % PALETTE.len()];
    let letter = name
        .chars()
        .find(|c| !c.is_whitespace())
        .map(|c| c.to_uppercase().to_string())
        .unwrap_or_else(|| "?".into());

    div()
        .size(px(58.0))
        .flex_none()
        .flex()
        .items_center()
        .justify_center()
        .rounded(px(14.0))
        .bg(gpui::linear_gradient(
            145.0,
            gpui::linear_color_stop(theme::color(top), 0.0),
            gpui::linear_color_stop(theme::color(bottom), 1.0),
        ))
        .child(
            div()
                .text_size(px(30.0))
                .font_family(theme::DISPLAY)
                .font_weight(gpui::FontWeight::SEMIBOLD)
                .text_color(theme::color(theme::TEXT))
                .child(letter),
        )
        .into_any_element()
}
