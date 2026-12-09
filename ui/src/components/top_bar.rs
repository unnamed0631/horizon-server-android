use gpui::{div, prelude::*, px, AnyElement, IntoElement, SharedString};

use crate::theme;

pub fn top_bar(
    title: impl Into<SharedString>,
    subtitle: impl Into<SharedString>,
    subtitle_color: u32,
    back: Option<AnyElement>,
    action: Option<AnyElement>,
) -> impl IntoElement {
    let title = title.into();
    let subtitle = subtitle.into();
    div()
        .w_full()
        .flex_shrink_0()
        .flex()
        .flex_row()
        .items_center()
        .gap_3()
        .px(px(theme::MARGIN))
        .pt(px(18.0))
        .pb(px(8.0))
        .child(
            div()
                .flex()
                .items_center()
                .when_some(back, |d, back| d.child(back)),
        )
        .child(
            div()
                .flex()
                .flex_col()
                .flex_1()
                .min_w(px(0.0))
                .gap(px(3.0))
                .child(
                    div()
                        .text_size(px(28.0))
                        .font_family(theme::DISPLAY)
                        .font_weight(gpui::FontWeight::SEMIBOLD)
                        .text_color(theme::color(theme::TEXT))
                        .truncate()
                        .child(title),
                )
                .when(!subtitle.is_empty(), |d| {
                    d.child(
                        div()
                            .text_size(px(12.0))
                            .text_color(theme::color(subtitle_color))
                            .truncate()
                            .child(subtitle),
                    )
                }),
        )
        .when_some(action, |d, action| d.child(action))
}
