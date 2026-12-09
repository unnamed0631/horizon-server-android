use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::format;

use crate::app::HorizonApp;
use crate::components::{button, card, empty_state, section_label, ButtonKind};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    slug: &str,
    _window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    let busy = app.busy.contains("createBackup")
        || app.busy.contains("restoreBackup")
        || app.busy.contains("deleteBackup");
    let slug_for_backup = slug.to_string();
    let entries = app.backups.clone().unwrap_or_default().entries;

    let mut body = div()
        .id("backups-scroll")
        .flex_1()
        .min_h(px(0.0))
        .overflow_y_scroll()
        .flex()
        .flex_col()
        .gap(px(theme::GAP))
        .px(px(theme::MARGIN))
        .pb_6()
        .child(
            card()
                .child(section_label("BACKUPS"))
                .child(
                    button(
                        "backup-now",
                        if busy { "Working" } else { "Back up now" },
                        ButtonKind::Primary,
                    )
                    .disabled(busy)
                    .on_click(cx.listener(move |this, _, window, cx| {
                        this.run_action(
                            "createBackup",
                            serde_json::json!({ "slug": slug_for_backup.clone() }),
                            window,
                            cx,
                        );
                    }))
                    .into_any(),
                ),
        );

    if entries.is_empty() {
        body = body.child(empty_state(
            "No backups yet",
            "Back up now writes one zip here. It can be applied with one tap.",
            None,
        ));
    }

    for entry in entries {
        let name = entry.name.clone();
        let apply_name = name.clone();
        let restore_slug = slug.to_string();
        let restore_name = name.clone();
        let delete_slug = slug.to_string();
        let delete_name = name.clone();
        let delete_confirm_name = name.clone();
        let mut card = card()
            .child(
                div().flex().flex_row().items_center().child(
                    div()
                        .flex()
                        .flex_col()
                        .flex_1()
                        .child(
                            div()
                                .text_base()
                                .font_family(theme::DISPLAY)
                                .child(entry.title.clone()),
                        )
                        .child(
                            div()
                                .text_xs()
                                .text_color(theme::color(theme::MUTED))
                                .child(format!(
                                    "{} · {}",
                                    entry.kind,
                                    format::bytes(entry.size_bytes)
                                )),
                        ),
                ),
            )
            .child(
                div()
                    .flex()
                    .flex_row()
                    .gap_2()
                    .child(
                        button("backup-apply", "Apply", ButtonKind::Secondary)
                            .disabled(busy)
                            .on_click(cx.listener(move |this, _, _, cx| {
                                this.backup_restore = Some(apply_name.clone());
                                cx.notify();
                            }))
                            .into_any(),
                    )
                    .child(
                        button("backup-delete", "Delete", ButtonKind::Danger)
                            .disabled(busy)
                            .on_click(cx.listener(move |this, _, _, cx| {
                                this.backup_delete = Some(delete_confirm_name.clone());
                                cx.notify();
                            }))
                            .into_any(),
                    ),
            );

        if app.backup_restore.as_deref() == Some(name.as_str()) {
            card = card
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::WARN))
                        .child("Replace the current world with this backup? The old world stays in backups/. The server restarts if it is running."),
                )
                .child(
                    div()
                        .flex()
                        .flex_row()
                        .gap_2()
                        .child(
                            button("restore-yes", "Apply", ButtonKind::Primary)
                                .on_click(cx.listener(move |this, _, window, cx| {
                                    this.backup_restore = None;
                                    this.run_action(
                                        "restoreBackup",
                                        serde_json::json!({
                                            "slug": restore_slug.clone(),
                                            "name": restore_name.clone()
                                        }),
                                        window,
                                        cx,
                                    );
                                }))
                                .into_any(),
                        )
                        .child(
                            button("restore-no", "Cancel", ButtonKind::Ghost)
                                .on_click(cx.listener(|this, _, _, cx| {
                                    this.backup_restore = None;
                                    cx.notify();
                                }))
                                .into_any(),
                        ),
                );
        }

        if app.backup_delete.as_deref() == Some(name.as_str()) {
            card = card
                .child(
                    div()
                        .text_sm()
                        .text_color(theme::color(theme::BAD))
                        .child(format!("Delete {}? This cannot be undone.", entry.title)),
                )
                .child(
                    div()
                        .flex()
                        .flex_row()
                        .gap_2()
                        .child(
                            button("backup-delete-yes", "Delete", ButtonKind::Danger)
                                .on_click(cx.listener(move |this, _, window, cx| {
                                    this.backup_delete = None;
                                    this.run_action(
                                        "deleteBackup",
                                        serde_json::json!({
                                            "slug": delete_slug.clone(),
                                            "name": delete_name.clone()
                                        }),
                                        window,
                                        cx,
                                    );
                                }))
                                .into_any(),
                        )
                        .child(
                            button("backup-delete-no", "Cancel", ButtonKind::Ghost)
                                .on_click(cx.listener(|this, _, _, cx| {
                                    this.backup_delete = None;
                                    cx.notify();
                                }))
                                .into_any(),
                        ),
                );
        }

        body = body.child(card);
    }

    body.into_any_element()
}
