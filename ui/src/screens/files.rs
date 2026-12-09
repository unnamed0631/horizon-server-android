use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::files::DirListing;
use horizon_core::format;
use horizon_core::nav::Route;

use crate::app::{FieldId, HorizonApp};
use crate::components::{
    back_button, button, card, empty_state, icon_button, icons::icon, material_theme, top_bar,
    ButtonKind, Icon, IconButtonTone,
};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    slug: &str,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    if app.files_slug.as_deref() != Some(slug) {
        app.files_slug = Some(slug.to_string());
        app.files_path.clear();
        app.dir = None;
        app.file_text = None;
        app.file_menu = None;
    }
    if app.dir.is_none() {
        app.load_dir(window, cx);
    }
    if app.pick_file {
        app.pick_file = false;
        app.choose_file(window, cx);
    }

    let dir = app.dir.clone().unwrap_or_else(|| DirListing {
        path: app.files_path.clone(),
        problem: "Loading".into(),
        ..Default::default()
    });
    let back = back_button("files-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();
    let import = button("files-import", "Import", ButtonKind::Secondary)
        .icon(Icon::Plus)
        .compact()
        .on_click(cx.listener(|this, _, _, cx| {
            this.pick_file = true;
            cx.notify();
        }))
        .into_any();

    let crumbs = breadcrumbs(app, slug, &dir.path, cx);

    let mut body = div()
        .id("files-scroll")
        .flex_1()
        .on_click(cx.listener(|this, _, _, cx| this.tap_background(cx)))
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pt(px(12.0))
        .pb(px(24.0));

    if !dir.problem.is_empty() && dir.problem != "Loading" {
        body = body.child(
            card().child(
                div()
                    .text_sm()
                    .text_color(theme::color(theme::MUTED))
                    .child(dir.problem.clone()),
            ),
        );
    }

    if dir.entries.is_empty() && dir.problem.is_empty() {
        body = body.child(empty_state(
            "This folder is empty",
            "Import a file to fill it.",
            None,
        ));
    }

    for entry in dir.entries.clone() {
        let entry_path = entry.path.clone();
        let is_dir = entry.dir;
        let is_text = horizon_core::files::is_text_name(&entry.name);
        let open_path = entry_path.clone();
        let view_path = entry_path.clone();
        let rename_path = entry_path.clone();
        let delete_path = entry_path.clone();
        let tile_color = if is_dir { theme::ACCENT } else { theme::MUTED };
        let tile_bg = if is_dir {
            theme::alpha(theme::ACCENT, 0.13)
        } else {
            theme::alpha(theme::TEXT, 0.06)
        };
        let meta = if is_dir {
            "Folder".to_string()
        } else {
            let modified = format::relative_time(entry.modified);
            if modified.is_empty() {
                format::bytes(entry.size_bytes)
            } else {
                format!("{} · {}", format::bytes(entry.size_bytes), modified)
            }
        };
        let menu_open = app.file_menu.as_deref() == Some(entry_path.as_str());
        let menu_path = entry_path.clone();

        let mut row = card()
            .p(px(14.0))
            .gap(px(10.0))
            .child(
                div()
                    .id(gpui::ElementId::Name(entry.name.clone().into()))
                    .flex()
                    .flex_row()
                    .items_center()
                    .gap(px(14.0))
                    .child(
                        div()
                            .size(px(50.0))
                            .flex_none()
                            .flex()
                            .items_center()
                            .justify_center()
                            .rounded(px(14.0))
                            .bg(tile_bg)
                            .child(icon(
                                if is_dir { Icon::Folder } else { Icon::File },
                                theme::color(tile_color),
                                24.0,
                            )),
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
                                    .text_size(px(16.0))
                                    .font_family(theme::DISPLAY)
                                    .font_weight(gpui::FontWeight::MEDIUM)
                                    .text_color(theme::color(theme::TEXT))
                                    .truncate()
                                    .child(entry.name.clone()),
                            )
                            .child(
                                div()
                                    .text_size(px(12.5))
                                    .text_color(theme::color(theme::MUTED))
                                    .truncate()
                                    .child(meta),
                            ),
                    )
                    .child(
                        icon_button(
                            gpui::ElementId::Name(format!("file-menu-{}", entry.name).into()),
                            Icon::Kebab,
                            IconButtonTone::Ghost,
                        )
                        .aria_label("File options")
                        .on_click(cx.listener(move |this, _, _, cx| {
                            cx.stop_propagation();
                            this.file_menu = if this.file_menu.as_deref() == Some(menu_path.as_str())
                            {
                                None
                            } else {
                                Some(menu_path.clone())
                            };
                            this.file_rename = None;
                            this.file_delete = None;
                            cx.notify();
                        })),
                    )
                    .on_click(cx.listener(move |this, _, window, cx| {
                        if is_dir {
                            this.files_path = open_path.clone();
                            this.dir = None;
                            this.file_menu = None;
                            this.load_dir(window, cx);
                        } else if is_text {
                            this.load_file(view_path.clone(), window, cx);
                        } else {
                            this.notify_toast("No preview for this file", crate::components::ToastKind::Info);
                        }
                        cx.notify();
                    })),
            );

        if menu_open {
            row = row.child(
                div()
                    .flex()
                    .flex_row()
                    .gap_2()
                    .child(
                        button("file-rename", "Rename", ButtonKind::Secondary)
                            .compact()
                            .on_click(cx.listener(move |this, _, _, cx| {
                                cx.stop_propagation();
                                this.file_rename = Some(rename_path.clone());
                                this.file_delete = None;
                                this.fields.set(
                                    FieldId::FileRename,
                                    rename_path.rsplit('/').next().unwrap_or(""),
                                );
                                cx.notify();
                            }))
                            .into_any(),
                    )
                    .child(
                        button("file-delete", "Delete", ButtonKind::Danger)
                            .compact()
                            .on_click(cx.listener(move |this, _, _, cx| {
                                cx.stop_propagation();
                                this.file_delete = Some(delete_path.clone());
                                this.file_rename = None;
                                cx.notify();
                            }))
                            .into_any(),
                    ),
            );
        }

        if app.file_rename.as_deref() == Some(entry_path.as_str()) {
            let value = app.fields.text(FieldId::FileRename).to_string();
            let field = app.fields.field(FieldId::FileRename);
            let input = gpui_mobile::components::material::TextInput::<HorizonApp>::new(
                "file-new-name",
                material_theme(),
            )
            .label("New name")
            .placeholder("New name")
            .value(&value)
            .cursor(field.cursor)
            .selection(field.selection)
            .focused(app.fields.focused == Some(FieldId::FileRename))
            .keyboard_type(gpui_mobile::KeyboardType::Default)
            .on_tap_notify(|_| crate::components::request_focus(FieldId::FileRename))
            .render(cx);
            let rename_slug = slug.to_string();
            let rename_target = entry_path.clone();
            row = row.child(input).child(
                button("file-rename-save", "Save", ButtonKind::Primary)
                    .on_click(cx.listener(move |this, _, window, cx| {
                        let name = this
                            .fields
                            .text(FieldId::FileRename)
                            .trim()
                            .to_string();
                        let path = rename_target.clone();
                        this.file_rename = None;
                        this.file_menu = None;
                        this.fields.blur();
                        this.run_action(
                            "renamePath",
                            serde_json::json!({
                                "slug": rename_slug.clone(),
                                "path": path,
                                "name": name
                            }),
                            window,
                            cx,
                        );
                        this.dir = None;
                        this.load_dir(window, cx);
                    }))
                    .into_any(),
            );
        }

        if app.file_delete.as_deref() == Some(entry_path.as_str()) {
            let delete_slug = slug.to_string();
            let delete_target = entry_path.clone();
            row = row
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::BAD_TEXT))
                        .child("Delete this? This cannot be undone."),
                )
                .child(
                    button("file-delete-yes", "Delete", ButtonKind::Danger)
                        .on_click(cx.listener(move |this, _, window, cx| {
                            let path = delete_target.clone();
                            this.file_delete = None;
                            this.file_menu = None;
                            this.run_action(
                                "deletePath",
                                serde_json::json!({
                                    "slug": delete_slug.clone(),
                                    "path": path
                                }),
                                window,
                                cx,
                            );
                            this.dir = None;
                            this.load_dir(window, cx);
                        }))
                        .into_any(),
                );
        }

        body = body.child(row);
    }

    if let Some(text) = app.file_text.clone() {
        body = body.child(
            card()
                .child(
                    div()
                        .text_size(px(12.0))
                        .font_weight(gpui::FontWeight::MEDIUM)
                        .text_color(theme::color(theme::MUTED))
                        .child(if text.truncated {
                            "Preview · truncated"
                        } else {
                            "Preview"
                        }),
                )
                .child(
                    div()
                        .font_family(theme::MONO)
                        .text_xs()
                        .text_color(theme::color(theme::MUTED))
                        .child(text.text),
                )
                .child(
                    button("close-preview", "Close", ButtonKind::Secondary)
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.file_text = None;
                            cx.notify();
                        }))
                        .into_any(),
                ),
        );
    }

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar(
            "Files",
            "",
            theme::MUTED,
            Some(back),
            Some(import),
        ))
        .child(crumbs)
        .child(body)
        .into_any_element()
}

fn breadcrumbs(
    app: &HorizonApp,
    slug: &str,
    path: &str,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let name = app.server_name(slug);
    let mut row = div()
        .w_full()
        .flex_shrink_0()
        .px(px(theme::MARGIN))
        .pb(px(8.0))
        .flex()
        .flex_col()
        .gap(px(10.0))
        .child(
            div()
                .flex()
                .flex_row()
                .items_center()
                .gap(px(6.0))
                .child(
                    div()
                        .id("crumb-home")
                        .text_size(px(13.0))
                        .font_weight(gpui::FontWeight::MEDIUM)
                        .text_color(theme::color(theme::ACCENT))
                        .active(|style| style.opacity(0.6))
                        .child("Home")
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.switch_main(Route::FilesRoot, cx);
                        })),
                )
                .child(
                    div()
                        .text_size(px(13.0))
                        .text_color(theme::color(theme::MUTED))
                        .child("/"),
                )
                .child(
                    div()
                        .id("crumb-server")
                        .text_size(px(13.0))
                        .font_weight(gpui::FontWeight::MEDIUM)
                        .text_color(theme::color(theme::TEXT))
                        .active(|style| style.opacity(0.6))
                        .child(name)
                        .on_click(cx.listener(move |this, _, window, cx| {
                            this.files_path.clear();
                            this.dir = None;
                            this.file_menu = None;
                            this.file_text = None;
                            this.load_dir(window, cx);
                            cx.notify();
                        })),
                ),
        )
        .child(div().h(px(1.0)).w_full().bg(theme::alpha(theme::BORDER, 0.8)));

    if !path.is_empty() {
        let mut accumulated = String::new();
        let parts: Vec<&str> = path.split('/').filter(|part| !part.is_empty()).collect();
        let mut trail = div().flex().flex_row().items_center().gap(px(6.0)).px(px(0.0));
        for (index, part) in parts.iter().enumerate() {
            accumulated.push_str(part);
            let target = accumulated.clone();
            let is_last = index + 1 == parts.len();
            let label = div()
                .id(gpui::ElementId::Name(format!("crumb-{}", index).into()))
                .text_size(px(12.5))
                .text_color(theme::color(if is_last {
                    theme::TEXT
                } else {
                    theme::MUTED
                }))
                .child((*part).to_string());
            let label = if is_last {
                label
            } else {
                label.on_click(cx.listener(move |this, _, window, cx| {
                    this.files_path = target.clone();
                    this.dir = None;
                    this.file_menu = None;
                    this.file_text = None;
                    this.load_dir(window, cx);
                    cx.notify();
                }))
            };
            trail = trail.child(label);
            if !is_last {
                trail = trail.child(
                    div()
                        .text_size(px(12.5))
                        .text_color(theme::color(theme::MUTED))
                        .child("/"),
                );
            }
        }
        row = row.child(trail);
    }

    row.into_any_element()
}
