use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::config::{self, ConfigDraft, Limits};
use horizon_core::format;

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    back_button, button, card, material_theme, memory_slider, section_label, switch, top_bar,
    ButtonKind,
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
    let weak_memory = weak.clone();
    let slider = memory_slider(
        "create-memory",
        memory,
        min_memory,
        max_memory,
        128,
        false,
        move |next, _window, cx| {
            weak_memory
                .update(cx, |this, cx| {
                    this.create_memory_mb = next;
                    this.create_draft.memory_mb = next;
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
    let world_input = field(
        app,
        cx,
        "create-world",
        "World folder",
        FieldId::CreateWorld,
        "world",
    );
    let seed_input = field(
        app,
        cx,
        "create-seed",
        "Seed",
        FieldId::CreateSeed,
        "Leave empty for a random seed",
    );
    let motd_input = field(
        app,
        cx,
        "create-motd",
        "MOTD",
        FieldId::CreateMotd,
        "A Horizon server",
    );
    let port_input = field(app, cx, "create-port", "Port", FieldId::CreatePort, "25565");
    let players_input = field(
        app,
        cx,
        "create-players",
        "Max players",
        FieldId::CreatePlayers,
        "20",
    );
    let idle_input = field(
        app,
        cx,
        "create-idle",
        "Pause when empty (minutes, 0 never)",
        FieldId::CreateIdle,
        "0",
    );
    let view_input = field(
        app,
        cx,
        "create-view",
        "View distance (chunks)",
        FieldId::CreateView,
        "10",
    );
    let sim_input = field(
        app,
        cx,
        "create-sim",
        "Simulation distance (chunks)",
        FieldId::CreateSim,
        "10",
    );
    let pack_input = field(
        app,
        cx,
        "create-pack",
        "Resource pack URL",
        FieldId::CreatePackUrl,
        "https://example.com/pack.zip",
    );

    let mode_row = choice_row(
        "Game mode",
        &["survival", "creative", "adventure", "spectator"],
        &app.create_draft.mode,
        {
            let weak = weak.clone();
            move |mode, _window, cx| {
                set_draft(&weak, cx, |draft| draft.mode = mode.to_string());
            }
        },
    );
    let difficulty_row = choice_row(
        "Difficulty",
        &["peaceful", "easy", "normal", "hard"],
        &app.create_draft.difficulty,
        {
            let weak = weak.clone();
            move |difficulty, _window, cx| {
                set_draft(&weak, cx, |draft| draft.difficulty = difficulty.to_string());
            }
        },
    );
    let hardcore_row = toggle_row(
        "Hardcore",
        "One life, no respawn",
        app.create_draft.hardcore,
        {
            let weak = weak.clone();
            move |_window, cx| {
                set_draft(&weak, cx, |draft| draft.hardcore = !draft.hardcore);
            }
        },
    );
    let online_row = toggle_row(
        "Online mode",
        "Microsoft accounts are checked; off lets any name join",
        app.create_draft.online_mode,
        {
            let weak = weak.clone();
            move |_window, cx| {
                set_draft(&weak, cx, |draft| draft.online_mode = !draft.online_mode);
            }
        },
    );
    let whitelist_row = toggle_row(
        "Whitelist",
        "Only listed players and operators may join",
        app.create_draft.whitelist,
        {
            let weak = weak.clone();
            move |_window, cx| {
                set_draft(&weak, cx, |draft| draft.whitelist = !draft.whitelist);
            }
        },
    );
    let low_memory_row = toggle_row(
        "Low memory",
        "No transparent huge pages: less idle memory, slightly slower ticks",
        app.create_draft.low_memory,
        {
            let weak = weak.clone();
            move |_window, cx| {
                set_draft(&weak, cx, |draft| draft.low_memory = !draft.low_memory);
            }
        },
    );
    let require_pack_row = toggle_row(
        "Required",
        "Players must accept the pack to join",
        app.create_draft.require_pack,
        {
            let weak = weak.clone();
            move |_window, cx| {
                set_draft(&weak, cx, |draft| draft.require_pack = !draft.require_pack);
            }
        },
    );

    let warning = config::memory_warning(app.app_state.device_free_bytes, memory);
    let mut memory_card = card()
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
                        .child("Memory budget"),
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
        );
    if let Some(warning) = warning {
        memory_card = memory_card.child(
            div()
                .text_xs()
                .text_color(theme::color(theme::WARN))
                .child(warning),
        );
    }

    let back = back_button("new-server-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();

    let create = button("create-submit", "Create server", ButtonKind::Primary)
        .full()
        .disabled(
            app.fields.text(FieldId::CreateName).trim().is_empty()
                || app.busy.contains("createServer"),
        )
        .on_click(cx.listener(|this, _, window, cx| {
            this.create_server(window, cx);
        }))
        .into_any();

    let scroll_handle = app.create_scroll.clone();
    let body = div()
        .id("new-server-scroll")
        .flex_1()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))
        .track_scroll(&scroll_handle)
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt_2()
        .pb_6()
        .child(card().child(section_label("NAME")).child(name_input))
        .child(
            card()
                .child(section_label("WORLD"))
                .child(world_input)
                .child(seed_input)
                .child(mode_row)
                .child(difficulty_row)
                .child(hardcore_row),
        )
        .child(
            card()
                .child(section_label("SERVER"))
                .child(motd_input)
                .child(port_input)
                .child(players_input)
                .child(online_row)
                .child(whitelist_row)
                .child(idle_input),
        )
        .child(
            card()
                .child(section_label("PERFORMANCE"))
                .child(view_input)
                .child(sim_input)
                .child(low_memory_row)
                .child(memory_card),
        )
        .child(
            card()
                .child(section_label("CONTENT"))
                .child(pack_input)
                .child(require_pack_row),
        )
        .child(
            card().child(create).child(
                button("create-cancel", "Cancel", ButtonKind::Ghost)
                    .full()
                    .on_click(cx.listener(|this, _, _, cx| {
                        this.fields.blur();
                        this.back(cx);
                    }))
                    .into_any(),
            ),
        );

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar("New server", "", theme::MUTED, Some(back), None))
        .child(body)
        .into_any_element()
}

impl HorizonApp {
    fn create_server(&mut self, window: &mut Window, cx: &mut gpui::Context<Self>) {
        let name = self.fields.text(FieldId::CreateName).trim().to_string();
        if name.is_empty() {
            self.set_error("Give the server a name.", window, cx);
            return;
        }
        let mut draft = self.create_draft.clone();
        draft.world_name = self.fields.text(FieldId::CreateWorld).trim().to_string();
        draft.seed = self.fields.text(FieldId::CreateSeed).trim().to_string();
        draft.motd = self.fields.text(FieldId::CreateMotd).trim().to_string();
        draft.pack_url = self.fields.text(FieldId::CreatePackUrl).trim().to_string();
        draft.port = parse_i32(self.fields.text(FieldId::CreatePort), -1);
        draft.max_players = parse_i32(self.fields.text(FieldId::CreatePlayers), -1);
        draft.idle_stop_minutes = parse_i32(self.fields.text(FieldId::CreateIdle), -1);
        draft.view_distance = parse_i32(self.fields.text(FieldId::CreateView), -1);
        draft.simulation_distance = parse_i32(self.fields.text(FieldId::CreateSim), -1);
        draft.memory_mb = self.create_memory_mb;
        let limits = Limits {
            max_memory_mb: self.app_state.max_memory_mb.max(512),
            min_memory_mb: 512,
            memory_step_mb: 128,
        };
        if let Some((_, message)) = config::validate(&draft, &limits).first() {
            self.set_error(message.clone(), window, cx);
            return;
        }
        self.create_draft = draft.clone();
        self.run_action(
            "createServer",
            serde_json::json!({
                "name": name,
                "port": draft.port,
                "memoryMb": draft.memory_mb,
                "world": draft.world_name,
                "config": draft,
            }),
            window,
            cx,
        );
        self.fields.blur();
        self.back(cx);
    }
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

fn choice_row(
    label: &'static str,
    choices: &'static [&'static str],
    selected: &str,
    on_choice: impl Fn(&'static str, &mut Window, &mut gpui::App) + 'static,
) -> AnyElement {
    let on_choice = std::rc::Rc::new(on_choice);
    let mut options = div().flex().flex_row().flex_wrap().gap_2();
    for choice in choices {
        let active = *choice == selected;
        let handler = on_choice.clone();
        options = options.child(
            div()
                .id(*choice)
                .h(px(36.0))
                .px_3()
                .flex()
                .items_center()
                .rounded(px(10.0))
                .bg(theme::color(if active {
                    theme::ACCENT
                } else {
                    theme::SURFACE_2
                }))
                .text_sm()
                .text_color(theme::color(if active {
                    theme::ON_ACCENT
                } else {
                    theme::MUTED
                }))
                .child(*choice)
                .on_click(move |_event, window, cx| handler(choice, window, cx)),
        );
    }
    div()
        .flex()
        .flex_col()
        .gap_2()
        .child(
            div()
                .text_xs()
                .text_color(theme::color(theme::MUTED))
                .child(label),
        )
        .child(options)
        .into_any_element()
}

fn toggle_row(
    label: &'static str,
    help: &'static str,
    value: bool,
    on_toggle: impl Fn(&mut Window, &mut gpui::App) + 'static,
) -> AnyElement {
    div()
        .id(label)
        .flex()
        .flex_row()
        .items_center()
        .gap_3()
        .child(
            div()
                .flex()
                .flex_col()
                .flex_1()
                .child(div().text_sm().child(label))
                .child(
                    div()
                        .text_xs()
                        .text_color(theme::color(theme::MUTED))
                        .child(help),
                ),
        )
        .child(switch(value))
        .on_click(move |_event, window, cx| on_toggle(window, cx))
        .into_any_element()
}

fn set_draft(
    weak: &gpui::WeakEntity<HorizonApp>,
    cx: &mut gpui::App,
    update: impl FnOnce(&mut ConfigDraft),
) {
    weak.update(cx, |this, cx| {
        update(&mut this.create_draft);
        cx.notify();
    })
    .ok();
}

fn parse_i32(value: &str, fallback: i32) -> i32 {
    value.trim().parse::<i32>().unwrap_or(fallback)
}
