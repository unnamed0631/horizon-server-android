use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::format;

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    back_button, button, card, material_theme, memory_slider, section_label, top_bar, ButtonKind,
};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let memory = app.create_memory_mb;
    let max_memory = app.app_state.max_memory_mb.max(512);
    let min_memory = 512;
    let weak = cx.entity().downgrade();
    let slider = memory_slider(
        "create-memory",
        memory,
        min_memory,
        max_memory,
        128,
        false,
        move |next, _window, cx| {
            weak.update(cx, |this, cx| {
                this.create_memory_mb = next;
                cx.notify();
            })
            .ok();
        },
    );

    let name_input = field(
        app,
        cx,
        "create-name",
        "Name",
        FieldId::CreateName,
        "My server",
    );
    let port_input = field(app, cx, "create-port", "Port", FieldId::CreatePort, "25565");

    let back = back_button("new-server-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();

    let create = button("create-submit", "Create server", ButtonKind::Primary)
        .full()
        .disabled(app.fields.text(FieldId::CreateName).trim().is_empty())
        .on_click(cx.listener(|this, _, window, cx| {
            let name = this.fields.text(FieldId::CreateName).trim().to_string();
            if name.is_empty() {
                this.set_error("Give the server a name.", window, cx);
                return;
            }
            let port = this
                .fields
                .text(FieldId::CreatePort)
                .trim()
                .parse::<i32>()
                .unwrap_or(25565);
            let memory = this
                .create_memory_mb
                .clamp(512, this.app_state.max_memory_mb.max(512));
            this.run_action(
                "createServer",
                serde_json::json!({
                    "name": name,
                    "port": port,
                    "memoryMb": memory
                }),
                window,
                cx,
            );
            this.back(cx);
        }))
        .into_any();

    let scroll = !crate::components::slider_touch_active();
    let body = div()
        .id("new-server-scroll")
        .flex_1()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))
        .min_h(px(0.0))
        .when(scroll, |d| d.overflow_y_scroll())
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt_2()
        .pb_6()
        .child(card().child(section_label("NAME")).child(name_input))
        .child(
            card()
                .child(section_label("NETWORK"))
                .child(port_input),
        )
        .child(
            card()
                .child(section_label("MEMORY"))
                .child(
                    div()
                        .flex()
                        .flex_row()
                        .items_center()
                        .child(
                            div()
                                .flex_1()
                                .text_sm()
                                .text_color(theme::color(theme::MUTED))
                                .child("Budget"),
                        )
                        .child(
                            div()
                                .text_size(px(18.0))
                                .font_family(theme::MONO)
                                .text_color(theme::color(theme::TEXT))
                                .child(format::bytes(memory as u64 * 1_048_576)),
                        ),
                )
                .child(slider)
                .child(
                    div()
                        .text_xs()
                        .text_color(theme::color(theme::MUTED))
                        .child(format!(
                            "{} free on this phone",
                            format::bytes(app.app_state.device_free_bytes)
                        )),
                ),
        )
        .child(
            card().child(create).child(
                button("create-cancel", "Cancel", ButtonKind::Ghost)
                    .full()
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.back(cx);
                    }))
                    .into_any(),
            ),
        );

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar(
            "New server",
            "",
            theme::MUTED,
            Some(back),
            None,
        ))
        .child(body)
        .into_any_element()
}

fn field(
    app: &mut HorizonApp,
    cx: &mut gpui::Context<HorizonApp>,
    id: &'static str,
    label: &'static str,
    field_id: FieldId,
    placeholder: &'static str,
) -> AnyElement {
    let value = app.fields.text(field_id).to_string();
    let field = app.fields.field(field_id);
    gpui_mobile::components::material::TextInput::<HorizonApp>::new(id, material_theme())
        .label(label)
        .placeholder(placeholder)
        .value(&value)
        .cursor(field.cursor)
        .selection(field.selection)
        .focused(app.fields.focused == Some(field_id))
        .keyboard_type(field_id.keyboard())
        .on_tap_notify(move |_| crate::components::request_focus(field_id))
        .render(cx)
        .into_any_element()
}
