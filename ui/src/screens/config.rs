use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::config::{self, ConfigDraft, Field, Limits};
use horizon_core::format;
use horizon_core::nav::ServerTab;

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    back_button, button, card, material_theme, memory_slider, section_label, top_bar, ButtonKind,
};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    slug: &str,
    return_tab: ServerTab,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    if app.pick_pack {
        app.pick_pack = false;
        app.choose_pack(_window, cx);
    }
    let Some(snapshot) = app.config.clone() else {
        return loading(app, slug, return_tab, cx);
    };
    let draft = app
        .config_draft
        .clone()
        .unwrap_or_else(|| snapshot.draft.clone());
    let running = snapshot.running;
    let name = app.server_name(slug);
    let config_slug = slug.to_string();

    let save = button("config-save", "Save", ButtonKind::Primary)
        .disabled(app.busy.contains("saveConfig") || !app.config_dirty)
        .on_click(cx.listener(move |this, _, window, cx| {
            this.save_config(&config_slug, window, cx);
        }))
        .into_any();
    let back = back_button("config-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();

    let weak = cx.entity().downgrade();
    let mode_row = choice_row(
        "Game mode",
        &["survival", "creative", "adventure", "spectator"],
        &draft.mode,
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
        &draft.difficulty,
        {
            let weak = weak.clone();
            move |difficulty, _window, cx| {
                set_draft(&weak, cx, |draft| draft.difficulty = difficulty.to_string());
            }
        },
    );
    let hardcore_row = toggle_row("Hardcore", "One life, no respawn", draft.hardcore, {
        let weak = weak.clone();
        move |_window, cx| {
            set_draft(&weak, cx, |draft| draft.hardcore = !draft.hardcore);
        }
    });
    let world = card()
        .child(section_label("WORLD"))
        .child(field_row(app, cx, "World folder", FieldId::ConfigWorld))
        .child(field_row(
            app,
            cx,
            "Seed (empty: random)",
            FieldId::ConfigSeed,
        ))
        .child(mode_row)
        .child(difficulty_row)
        .child(hardcore_row);

    let server = card()
        .child(section_label("SERVER"))
        .child(field_row(app, cx, "Server name", FieldId::ConfigName))
        .child(field_row(app, cx, "MOTD", FieldId::ConfigMotd))
        .child(field_row(app, cx, "Port", FieldId::ConfigPort))
        .child(field_row(app, cx, "Max players", FieldId::ConfigPlayers))
        .child(toggle_row(
            "Online mode",
            "Microsoft accounts are checked; off lets any name join",
            draft.online_mode,
            {
                let weak = weak.clone();
                move |_window, cx| {
                    set_draft(&weak, cx, |draft| draft.online_mode = !draft.online_mode);
                }
            },
        ))
        .child(toggle_row(
            "Whitelist",
            "Only listed players and operators may join",
            draft.whitelist,
            {
                let weak = weak.clone();
                move |_window, cx| {
                    set_draft(&weak, cx, |draft| draft.whitelist = !draft.whitelist);
                }
            },
        ))
        .child(field_row(
            app,
            cx,
            "Idle stop (minutes, 0 never)",
            FieldId::ConfigIdle,
        ));

    let memory = draft.memory_mb;
    let weak_memory = weak.clone();
    let memory_row = div()
        .flex()
        .flex_col()
        .gap_2()
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .child(
                    div()
                        .flex_1()
                        .text_sm()
                        .text_color(theme::color(theme::TEXT))
                        .child("Memory budget"),
                )
                .child(
                    div()
                        .text_base()
                        .font_family(theme::MONO)
                        .text_color(theme::color(theme::TEXT))
                        .child(format::bytes(memory as u64 * 1_048_576)),
                ),
        )
        .child(memory_slider(
            "config-memory",
            memory,
            snapshot.min_memory_mb,
            snapshot.max_memory_mb,
            snapshot.memory_step_mb,
            running,
            move |next, _window, cx| {
                weak_memory
                    .update(cx, |this, cx| {
                        if let Some(draft) = this.config_draft.as_mut() {
                            draft.memory_mb = next;
                        }
                        this.config_dirty = true;
                        cx.notify();
                    })
                    .ok();
            },
        ))
        .child(
            div()
                .text_xs()
                .text_color(theme::color(theme::MUTED))
                .child(format!(
                    "Drag the track. {} total, {} free on the phone. Range {} to {} MB in {} MB steps.",
                    format::bytes(app.app_state.device_total_bytes),
                    format::bytes(snapshot.device_free_bytes),
                    snapshot.min_memory_mb,
                    snapshot.max_memory_mb,
                    snapshot.memory_step_mb
                )),
        )
        .when_some(
            config::memory_warning(snapshot.device_free_bytes, memory),
            |d, warning| {
                d.child(
                    div()
                        .text_xs()
                        .text_color(theme::color(theme::WARN))
                        .child(warning),
                )
            },
        )
        .when(running, |d| {
            d.child(
                div()
                    .text_xs()
                    .text_color(theme::color(theme::WARN))
                    .child("Stop the server before changing the memory budget."),
            )
        });

    let weak_view = weak.clone();
    let view_row = labeled_slider(
        "View distance",
        memory_slider(
            "config-view",
            draft.view_distance,
            2,
            32,
            1,
            running,
            move |next, _window, cx| {
                set_draft(&weak_view, cx, |draft| draft.view_distance = next);
            },
        ),
        format!("{} chunks", draft.view_distance),
        running,
    );
    let weak_sim = weak.clone();
    let sim_row = labeled_slider(
        "Simulation distance",
        memory_slider(
            "config-sim",
            draft.simulation_distance,
            2,
            32,
            1,
            running,
            move |next, _window, cx| {
                set_draft(&weak_sim, cx, |draft| draft.simulation_distance = next);
            },
        ),
        format!("{} chunks", draft.simulation_distance),
        running,
    );

    let performance = card()
        .child(section_label("PERFORMANCE"))
        .child(view_row)
        .child(sim_row)
        .child(memory_row);

    let content = card()
        .child(section_label("CONTENT"))
        .child(field_row(app, cx, "Resource pack URL", FieldId::PackUrl))
        .child(
            div()
                .flex()
                .flex_row()
                .gap_2()
                .child(
                    button("choose-pack", "Choose .zip", ButtonKind::Secondary)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.pick_pack = true;
                            cx.notify();
                        }))
                        .into_any(),
                )
                .child(
                    button("clear-pack", "Remove", ButtonKind::Secondary)
                        .on_click(cx.listener(move |this, _, window, cx| {
                            let slug = this.current_slug().unwrap_or_default().to_string();
                            this.run_action(
                                "clearPack",
                                serde_json::json!({ "slug": slug }),
                                window,
                                cx,
                            );
                        }))
                        .into_any(),
                ),
        )
        .child(toggle_row(
            "Required",
            "Players must accept the pack to join",
            draft.require_pack,
            {
                let weak = weak.clone();
                move |_window, cx| {
                    set_draft(&weak, cx, |draft| draft.require_pack = !draft.require_pack);
                }
            },
        ));

    let delete_slug = slug.to_string();
    let mut danger = card()
        .child(section_label("DANGER"))
        .child(
            div()
                .text_sm()
                .text_color(theme::color(theme::MUTED))
                .child("Deleting removes this server's folder: world, logs and backups."),
        )
        .child(
            button("config-delete", "Delete this server", ButtonKind::Danger)
                .disabled(running)
                .on_click(cx.listener(move |this, _, _, cx| {
                    this.delete_target = Some(delete_slug.clone());
                    cx.notify();
                }))
                .into_any(),
        );

    if app.delete_target.as_deref() == Some(slug) {
        let delete_slug = slug.to_string();
        danger = danger.child(
            div()
                .flex()
                .flex_col()
                .gap_2()
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::BAD))
                        .child(format!("Delete {}? This cannot be undone.", name)),
                )
                .child(
                    div()
                        .flex()
                        .flex_row()
                        .gap_2()
                        .child(
                            button("config-delete-yes", "Delete", ButtonKind::Danger)
                                .on_click(cx.listener(move |this, _, window, cx| {
                                    let slug = delete_slug.clone();
                                    this.delete_target = None;
                                    this.config_dirty = false;
                                    this.run_action(
                                        "deleteServer",
                                        serde_json::json!({ "slug": slug }),
                                        window,
                                        cx,
                                    );
                                    this.nav.reset(horizon_core::nav::Route::Servers);
                                    cx.notify();
                                }))
                                .into_any(),
                        )
                        .child(
                            button("config-delete-no", "Cancel", ButtonKind::Ghost)
                                .on_click(cx.listener(|this, _, _, cx| {
                                    this.delete_target = None;
                                    cx.notify();
                                }))
                                .into_any(),
                        ),
                ),
        );
    }

    let _ = return_tab;
    let sections = vec![
        world.into_any_element(),
        server.into_any_element(),
        performance.into_any_element(),
        content.into_any_element(),
        danger.into_any_element(),
    ];
    let page = scroll(name, save, back, sections, cx);
    if app.confirm_discard {
        discard_overlay(page, cx)
    } else {
        page
    }
}

fn discard_overlay(page: AnyElement, cx: &mut gpui::Context<HorizonApp>) -> AnyElement {
    div()
        .relative()
        .size_full()
        .child(page)
        .child(
            div()
                .id("discard-scrim")
                .absolute()
                .top(px(0.0))
                .left(px(0.0))
                .size_full()
                .flex()
                .items_center()
                .justify_center()
                .px(px(theme::MARGIN))
                .bg(gpui::hsla(0.0, 0.0, 0.0, 0.66))
                .on_click(cx.listener(|this, _, _, cx| {
                    this.confirm_discard = false;
                    cx.notify();
                }))
                .child(
                    div()
                        .id("discard-dialog")
                        .w_full()
                        .max_w(px(340.0))
                        .child(confirm_discard_card(cx))
                        .on_click(|_, _, cx| cx.stop_propagation()),
                ),
        )
        .into_any_element()
}

fn confirm_discard_card(cx: &mut gpui::Context<HorizonApp>) -> AnyElement {
    card()
        .child(section_label("UNSAVED CHANGES"))
        .child(
            div()
                .text_sm()
                .text_color(theme::color(theme::TEXT))
                .child("Leave this screen without saving?"),
        )
        .child(
            div()
                .w_full()
                .flex()
                .flex_row()
                .justify_between()
                .gap_2()
                .child(
                    button("discard-yes", "Discard", ButtonKind::Danger)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.config_dirty = false;
                            this.confirm_discard = false;
                            this.back(cx);
                        }))
                        .into_any(),
                )
                .child(
                    button("discard-no", "Keep editing", ButtonKind::Secondary)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.confirm_discard = false;
                            cx.notify();
                        }))
                        .into_any(),
                ),
        )
        .into_any_element()
}

fn scroll(
    name: String,
    save: AnyElement,
    back: AnyElement,
    sections: Vec<AnyElement>,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let scroll = !crate::components::slider_touch_active();
    let mut body = div()
        .id("config-scroll")
        .flex_1()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))

        .min_h(px(0.0))
        .when(scroll, |d| d.overflow_y_scroll())
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pb_6();
    for section in sections {
        body = body.child(section);
    }
    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar(
            "Config",
            name,
            theme::MUTED,
            Some(back),
            Some(save),
        ))
        .child(body)
        .into_any_element()
}

fn loading(
    app: &mut HorizonApp,
    slug: &str,
    _return_tab: ServerTab,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let back = back_button("config-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();
    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar(
            "Config",
            app.server_name(slug),
            theme::MUTED,
            Some(back),
            None,
        ))
        .child(
            div().p(px(theme::MARGIN)).child(
                card().child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::MUTED))
                        .child("Reading server.toml."),
                ),
            ),
        )
        .into_any_element()
}

fn labeled_slider(
    label: &'static str,
    slider: AnyElement,
    value: String,
    _disabled: bool,
) -> AnyElement {
    div()
        .flex()
        .flex_col()
        .gap_1()
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .child(
                    div()
                        .flex_1()
                        .text_sm()
                        .text_color(theme::color(theme::TEXT))
                        .child(label),
                )
                .child(
                    div()
                        .text_sm()
                        .font_family(theme::MONO)
                        .text_color(theme::color(theme::MUTED))
                        .child(value),
                ),
        )
        .child(slider)
        .into_any_element()
}

fn placeholder_for(id: FieldId) -> &'static str {
    match id {
        FieldId::ConfigName => "My server",
        FieldId::ConfigWorld => "world",
        FieldId::ConfigSeed => "Leave empty for a random seed",
        FieldId::ConfigMotd => "A Horizon server",
        FieldId::ConfigPort => "25565",
        FieldId::ConfigPlayers => "20",
        FieldId::ConfigIdle => "0",
        FieldId::PackUrl => "https://example.com/pack.zip",
        FieldId::ServerQuery => "Search servers",
        FieldId::FileRename => "New name",
        _ => "",
    }
}

fn field_row(
    app: &mut HorizonApp,
    cx: &mut gpui::Context<HorizonApp>,
    label: &'static str,
    id: FieldId,
) -> AnyElement {
    let value = app.fields.text(id).to_string();
    let field = app.fields.field(id);
    gpui_mobile::components::material::TextInput::<HorizonApp>::new(label, material_theme())
        .label(label)
        .placeholder(placeholder_for(id))
        .value(&value)
        .cursor(field.cursor)
        .selection(field.selection)
        .focused(app.fields.focused == Some(id))
        .keyboard_type(id.keyboard())
        .on_tap_notify(move |_| crate::components::request_focus(id))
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
        .child(crate::components::switch(value))
        .on_click(move |_event, window, cx| on_toggle(window, cx))
        .into_any_element()
}

fn set_draft(
    weak: &gpui::WeakEntity<HorizonApp>,
    cx: &mut gpui::App,
    update: impl FnOnce(&mut ConfigDraft),
) {
    weak.update(cx, |this, cx| {
        if let Some(draft) = this.config_draft.as_mut() {
            update(draft);
        }
        this.config_dirty = true;
        cx.notify();
    })
    .ok();
}

impl HorizonApp {
    pub fn save_config(&mut self, slug: &str, window: &mut Window, cx: &mut gpui::Context<Self>) {
        let Some(snapshot) = self.config.clone() else {
            return;
        };
        let Some(mut draft) = self.config_draft.clone() else {
            return;
        };
        let new_name = self.fields.text(FieldId::ConfigName).trim().to_string();
        if new_name.is_empty() {
            self.set_error("Give the server a name.", window, cx);
            return;
        }
        let current_name = self.server_name(slug);
        draft.world_name = self.fields.text(FieldId::ConfigWorld).trim().to_string();
        draft.seed = self.fields.text(FieldId::ConfigSeed).trim().to_string();
        draft.motd = self.fields.text(FieldId::ConfigMotd).trim().to_string();
        draft.pack_url = self.fields.text(FieldId::PackUrl).trim().to_string();
        draft.port = parse_i32(self.fields.text(FieldId::ConfigPort), draft.port);
        draft.max_players = parse_i32(self.fields.text(FieldId::ConfigPlayers), draft.max_players);
        draft.idle_stop_minutes = parse_i32(
            self.fields.text(FieldId::ConfigIdle),
            draft.idle_stop_minutes,
        );
        draft.view_distance = parse_i32(self.fields.text(FieldId::ConfigView), draft.view_distance);
        draft.simulation_distance = parse_i32(
            self.fields.text(FieldId::ConfigSim),
            draft.simulation_distance,
        );
        let limits = Limits {
            max_memory_mb: snapshot.max_memory_mb,
            min_memory_mb: snapshot.min_memory_mb,
            memory_step_mb: snapshot.memory_step_mb,
        };
        let errors = config::validate(&draft, &limits);
        if let Some((field, message)) = errors.first() {
            let _ = field;
            self.set_error(message.clone(), window, cx);
            return;
        }
        self.config_dirty = false;
        if new_name != current_name {
            self.run_action(
                "renameServer",
                serde_json::json!({ "slug": slug, "name": new_name }),
                window,
                cx,
            );
        }
        self.run_action(
            "saveConfig",
            serde_json::json!({ "slug": slug, "config": draft }),
            window,
            cx,
        );
    }
}

fn parse_i32(value: &str, fallback: i32) -> i32 {
    value.trim().parse::<i32>().unwrap_or(fallback)
}

fn _field_label(field: Field) -> &'static str {
    match field {
        Field::Port => "Port",
        Field::MaxPlayers => "Max players",
        Field::Idle => "Idle stop",
        Field::Memory => "Memory",
        Field::WorldName => "World folder",
        Field::View => "View distance",
        Field::Sim => "Simulation distance",
    }
}
