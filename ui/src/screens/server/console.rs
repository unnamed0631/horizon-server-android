use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use crate::app::{FieldId, HorizonApp};
use crate::components::{button, material_theme, ButtonKind};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    slug: &str,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    if app.log_slug.as_deref() != Some(slug) {
        app.log_slug = Some(slug.to_string());
        app.log_buffer.clear();
        app.log_seq = 1;
        app.log_follow = true;
        app.log_rearm = false;
    }
    let max = app.log_scroll.max_offset();
    let offset = app.log_scroll.offset();
    let at_bottom = max.y <= px(0.0) || -offset.y >= max.y - px(24.0);
    if app.log_follow {
        if app.log_rearm || at_bottom {
            app.log_rearm = false;
            app.log_scroll.scroll_to_bottom();
        } else {
            app.log_follow = false;
        }
    }
    let mut lines = div()
        .id("console-log")
        .track_scroll(&app.log_scroll)
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))

        .flex_1()
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap_1()
        .p_3()
        .font_family(theme::MONO)
        .text_xs();
    if app.log_buffer.is_empty() {
        lines = lines.child(
            div()
                .text_color(theme::color(theme::MUTED))
                .child("No output yet."),
        );
    }
    let tail: Vec<&String> = app.log_buffer.lines().rev().take(250).collect();
    for line in tail.into_iter().rev() {
        let color = if line.starts_with("!!") {
            theme::BAD
        } else if line.contains("WARN") {
            theme::WARN
        } else {
            theme::MUTED
        };
        lines = lines.child(div().text_color(theme::color(color)).child(line.clone()));
    }

    let theme_material = material_theme();
    let command = app.fields.text(FieldId::ConsoleCommand).to_string();
    let focused = app.fields.focused;
    let command_input = gpui_mobile::components::material::TextInput::<HorizonApp>::new(
        "console-command",
        theme_material,
    )
    .placeholder("Type a command, for example list")
    .value(&command)
    .cursor(app.fields.field(FieldId::ConsoleCommand).cursor)
    .selection(app.fields.field(FieldId::ConsoleCommand).selection)
    .focused(focused == Some(FieldId::ConsoleCommand))
    .keyboard_type(gpui_mobile::KeyboardType::Default)
    .on_tap_notify(|_| crate::components::request_focus(FieldId::ConsoleCommand))
    .render(cx);

    let follow = app.log_follow;
    div()
        .flex()
        .flex_col()
        .size_full()
        .min_h(px(0.0))
        .overflow_hidden()
        .child(
            div()
                .flex_1()
                .min_h(px(0.0))
                .flex()
                .flex_col()
                .child(lines)
                .when(!follow, |d| {
                    d.child(
                        div().px(px(theme::MARGIN)).pb_2().flex().flex_row().justify_end().child(
                            button("latest", "Latest", ButtonKind::Secondary)
                                .compact()
                                .on_click(cx.listener(|this, _, _, cx| {
                                    this.log_follow = true;
                                    this.log_rearm = true;
                                    cx.notify();
                                }))
                                .into_any(),
                        ),
                    )
                }),
        )
        .child(
            div()
                .w_full()
                .flex_shrink_0()
                .p_3()
                .flex()
                .flex_row()
                .items_end()
                .gap_2()
                .bg(theme::color(theme::SURFACE))
                .border_t_1()
                .border_color(theme::color(theme::BORDER))
                .child(div().flex_1().child(command_input))
                .child(
                    button("send", "Send", ButtonKind::Primary)
                        .on_click(cx.listener(|this, _, window, cx| {
                            this.send_console(window, cx);
                        }))
                        .into_any(),
                ),
        )
        .into_any_element()
}
