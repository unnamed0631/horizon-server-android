use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::files::DirListing;
use horizon_core::format;
use horizon_core::model::ServerCard;
use horizon_core::nav::Route;

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    button, empty_state, icon_button, icons::icon, main_nav, request_focus, search_theme,
    skeleton_card, ButtonKind, Icon, IconButtonTone, MainTab,
};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    if app.loaded && !app.files_home_loaded {
        app.load_files_home(window, cx);
    }

    let query = app.fields.text(FieldId::FileQuery).trim().to_lowercase();
    let servers: Vec<ServerCard> = app
        .app_state
        .servers
        .iter()
        .filter(|server| {
            query.is_empty()
                || server.name.to_lowercase().contains(&query)
                || server.slug.to_lowercase().contains(&query)
        })
        .cloned()
        .collect();

    let nav_entity = cx.entity().downgrade();
    let add_entity = cx.entity().downgrade();
    let nav = main_nav(
        MainTab::Files,
        move |tab, _window, cx| {
            nav_entity
                .update(cx, |this, cx| this.switch_main_tab(tab, cx))
                .ok();
        },
        move |_window, cx| {
            add_entity
                .update(cx, |this, cx| this.go(Route::NewServer, cx))
                .ok();
        },
    );

    let mut list = div()
        .id("files-home-scroll")
        .flex_1()
        .min_h(px(0.0))
        .overflow_y_scroll()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt_3()
        .pb(px(24.0));

    if !app.loaded {
        list = list.child(skeleton_card()).child(skeleton_card());
    } else if servers.is_empty() && app.files_home_loaded {
        list = list.child(if query.is_empty() {
            empty_state(
                "No servers yet",
                "Create a server to get a folder.",
                Some(
                    button("files-empty-create", "Create a server", ButtonKind::Primary)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.go(Route::NewServer, cx);
                        }))
                        .into_any(),
                ),
            )
        } else {
            empty_state("No match", "No server uses that name.", None)
        });
    } else {
        for server in &servers {
            list = list.child(folder_row(app, server, cx));
        }
    }

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(
            div()
                .w_full()
                .flex_shrink_0()
                .px(px(theme::MARGIN))
                .pt(px(22.0))
                .child(
                    div()
                        .text_size(px(30.0))
                        .font_family(theme::DISPLAY)
                        .font_weight(gpui::FontWeight::SEMIBOLD)
                        .text_color(theme::color(theme::TEXT))
                        .child("Files"),
                ),
        )
        .child(
            div()
                .w_full()
                .flex_shrink_0()
                .px(px(theme::MARGIN))
                .pt(px(20.0))
                .child(search_field(app, cx)),
        )
        .child(
            div()
                .w_full()
                .flex_shrink_0()
                .px(px(theme::MARGIN))
                .pt(px(18.0))
                .pb(px(10.0))
                .flex()
                .flex_col()
                .gap(px(10.0))
                .child(
                    div()
                        .text_size(px(13.0))
                        .font_weight(gpui::FontWeight::MEDIUM)
                        .text_color(theme::color(theme::ACCENT))
                        .child("Home"),
                )
                .child(div().h(px(1.0)).w_full().bg(theme::alpha(theme::BORDER, 0.8))),
        )
        .child(list)
        .child(nav)
        .into_any_element()
}

fn search_field(app: &mut HorizonApp, cx: &mut gpui::Context<HorizonApp>) -> AnyElement {
    let value = app.fields.text(FieldId::FileQuery).to_string();
    let field = app.fields.field(FieldId::FileQuery);
    let input = gpui_mobile::components::material::TextInput::<HorizonApp>::new(
        "files-search",
        search_theme(),
    )
    .placeholder("Search files...")
    .value(&value)
    .cursor(field.cursor)
    .selection(field.selection)
    .focused(app.fields.focused == Some(FieldId::FileQuery))
    .keyboard_type(gpui_mobile::KeyboardType::Default)
    .on_tap_notify(|_| request_focus(FieldId::FileQuery))
    .render(cx);

    div()
        .w_full()
        .h(px(52.0))
        .flex()
        .flex_row()
        .items_center()
        .gap(px(10.0))
        .px(px(16.0))
        .rounded_full()
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.9))
        .child(icon(Icon::Search, theme::color(theme::MUTED), 20.0))
        .child(div().flex_1().min_w(px(0.0)).child(input))
        .into_any_element()
}

fn folder_row(
    app: &HorizonApp,
    server: &ServerCard,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let slug = server.slug.clone();
    let open_slug = slug.clone();
    let options_slug = slug.clone();
    let meta = folder_meta(app.files_home.get(&slug));

    div()
        .id(format!("folder-{}", slug))
        .w_full()
        .flex()
        .flex_row()
        .items_center()
        .gap(px(14.0))
        .p(px(14.0))
        .rounded(px(theme::RADIUS))
        .bg(theme::color(theme::SURFACE))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.9))
        .active(|style| style.opacity(0.92))
        .on_click(cx.listener(move |this, _, _, cx| {
            this.go(
                Route::Files {
                    slug: open_slug.clone(),
                },
                cx,
            );
        }))
        .child(
            div()
                .size(px(54.0))
                .flex_none()
                .flex()
                .items_center()
                .justify_center()
                .rounded(px(15.0))
                .bg(theme::alpha(theme::ACCENT, 0.13))
                .child(icon(Icon::Folder, theme::color(theme::ACCENT), 26.0)),
        )
        .child(
            div()
                .flex()
                .flex_col()
                .flex_1()
                .min_w(px(0.0))
                .gap(px(4.0))
                .child(
                    div()
                        .text_size(px(17.0))
                        .font_family(theme::DISPLAY)
                        .font_weight(gpui::FontWeight::SEMIBOLD)
                        .text_color(theme::color(theme::TEXT))
                        .truncate()
                        .child(server.name.clone()),
                )
                .child(
                    div()
                        .text_size(px(13.0))
                        .text_color(theme::color(theme::MUTED))
                        .truncate()
                        .child(meta),
                ),
        )
        .child(
            icon_button(
                format!("folder-options-{}", slug),
                Icon::Kebab,
                IconButtonTone::Ghost,
            )
            .aria_label("Server options")
            .on_click(cx.listener(move |this, _, _, cx| {
                cx.stop_propagation();
                this.go(
                    Route::Config {
                        slug: options_slug.clone(),
                        return_tab: horizon_core::nav::ServerTab::Overview,
                    },
                    cx,
                );
            })),
        )
        .into_any_element()
}

fn folder_meta(dir: Option<&DirListing>) -> String {
    let Some(dir) = dir else {
        return "Loading...".into();
    };
    let count = dir.entries.len();
    let count_label = match count {
        0 => "Empty".to_string(),
        1 => "1 item".to_string(),
        other => format!("{other} items"),
    };
    if count == 0 {
        return count_label;
    }
    let modified = dir
        .entries
        .iter()
        .map(|entry| entry.modified)
        .max()
        .filter(|modified| *modified > 0);
    match modified.map(format::relative_time) {
        Some(label) if !label.is_empty() => format!("{count_label} · {label}"),
        _ => count_label,
    }
}
