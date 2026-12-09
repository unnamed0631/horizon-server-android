use std::cell::Cell;
use std::rc::Rc;

use gpui::{
    canvas, div, prelude::*, px, relative, AnyElement, Bounds, IntoElement, MouseButton, Pixels,
    TouchDragEvent, TouchPhase, Window,
};

use crate::theme;

thread_local! {
    /// The slider currently owning the touch contact. This survives re-renders.
    static CLAIMED_SLIDER: Cell<Option<&'static str>> = const { Cell::new(None) };
    /// True while a finger is on a slider, so the parent can stop scrolling.
    static SLIDER_ACTIVE: Cell<bool> = const { Cell::new(false) };
}

pub fn slider_touch_active() -> bool {
    SLIDER_ACTIVE.with(|active| active.get())
}

fn snapped(ratio: f32, min: i32, max: i32, step: i32) -> i32 {
    let step = step.max(1);
    let steps = ((max - min) as f32 / step as f32).round();
    let value = min + (ratio.clamp(0.0, 1.0) * steps).round() as i32 * step;
    value.clamp(min, max)
}

fn contains_with_slop(point: gpui::Point<Pixels>, rect: Bounds<Pixels>, slop: f32) -> bool {
    let x = point.x.as_f32();
    let y = point.y.as_f32();
    let left = rect.origin.x.as_f32() - slop;
    let top = rect.origin.y.as_f32() - slop;
    let right = left + rect.size.width.as_f32() + slop * 2.0;
    let bottom = top + rect.size.height.as_f32() + slop * 2.0;
    x >= left && x <= right && y >= top && y <= bottom
}

fn ratio_at(position_x: Pixels, rect: Bounds<Pixels>) -> f32 {
    let width = rect.size.width.as_f32();
    if width <= 0.0 {
        return 0.0;
    }
    ((position_x.as_f32() - rect.origin.x.as_f32()) / width).clamp(0.0, 1.0)
}

/// A slider that handles Android touch drags and desktop mouse drags.
///
/// Android turns a finger drag into a `TouchDragEvent`. Calling
/// `window.prevent_default()` on `TouchPhase::Started` claims the contact so
/// the parent scroll view does not pan, then `Moved` reaches this control.
pub fn memory_slider(
    id: &'static str,
    value: i32,
    min: i32,
    max: i32,
    step: i32,
    disabled: bool,
    on_change: impl Fn(i32, &mut Window, &mut gpui::App) + 'static,
) -> AnyElement {
    let span = (max - min).max(step).max(1);
    let fraction = ((value - min) as f32 / span as f32).clamp(0.0, 1.0);
    let bounds = Rc::new(Cell::new(Bounds::<Pixels>::default()));
    let on_change = Rc::new(on_change);

    let tap_bounds = bounds.clone();
    let tap_change = on_change.clone();
    let click_bounds = bounds.clone();
    let click_change = on_change.clone();
    let move_bounds = bounds.clone();
    let move_change = on_change.clone();
    let touch_change = on_change.clone();

    let track = if disabled {
        theme::color(theme::SURFACE)
    } else {
        theme::color(theme::INPUT)
    };
    let fill = if disabled {
        theme::color(theme::BORDER)
    } else {
        theme::color(theme::ACCENT)
    };
    let thumb = if disabled {
        theme::color(theme::MUTED)
    } else {
        theme::color(theme::ON_ACCENT)
    };

    let control = div()
        .id(id)
        .w_full()
        .h(px(56.0))
        .flex()
        .items_center()
        .when(!disabled, |d| {
            d.on_click(move |event, window, cx| {
                let rect = click_bounds.get();
                click_change(
                    snapped(ratio_at(event.position().x, rect), min, max, step),
                    window,
                    cx,
                );
                cx.stop_propagation();
            })
            .on_mouse_down(MouseButton::Left, move |event, window, cx| {
                let rect = tap_bounds.get();
                tap_change(
                    snapped(ratio_at(event.position.x, rect), min, max, step),
                    window,
                    cx,
                );
                cx.stop_propagation();
            })
            .on_mouse_move(move |event, window, cx| {
                if event.pressed_button == Some(MouseButton::Left) {
                    let rect = move_bounds.get();
                    move_change(
                        snapped(ratio_at(event.position.x, rect), min, max, step),
                        window,
                        cx,
                    );
                    cx.stop_propagation();
                }
            })
        })
        .child(
            div()
                .relative()
                .w_full()
                .h(px(8.0))
                .rounded_full()
                .bg(track)
                .child(div().h_full().w(relative(fraction)).rounded_full().bg(fill))
                .child(
                    div()
                        .absolute()
                        .top(px(-8.0))
                        .left(relative(fraction))
                        .ml(px(-11.0))
                        .size(px(22.0))
                        .rounded_full()
                        .bg(thumb)
                        .border_1()
                        .border_color(theme::color(theme::BORDER)),
                ),
        )
        .when(!disabled, |d| {
            d.child(
                canvas(
                    |_, _, _| (),
                    move |bounds, _, window, _| {
                        let on_change = touch_change.clone();
                        window.on_mouse_event(
                            move |event: &TouchDragEvent, phase, window, cx| {
                                if !phase.bubble() {
                                    return;
                                }
                                match event.phase {
                                    TouchPhase::Started => {
                                        if contains_with_slop(
                                            event.start_position,
                                            bounds,
                                            16.0,
                                        ) {
                                            CLAIMED_SLIDER.with(|claimed| claimed.set(Some(id)));
                                            SLIDER_ACTIVE.with(|active| active.set(true));
                                            window.prevent_default();
                                            cx.stop_propagation();
                                            on_change(
                                                snapped(
                                                    ratio_at(event.position.x, bounds),
                                                    min,
                                                    max,
                                                    step,
                                                ),
                                                window,
                                                cx,
                                            );
                                        }
                                    }
                                    TouchPhase::Moved
                                        if CLAIMED_SLIDER.with(|claimed| claimed.get())
                                            == Some(id) =>
                                    {
                                        on_change(
                                            snapped(
                                                ratio_at(event.position.x, bounds),
                                                min,
                                                max,
                                                step,
                                            ),
                                            window,
                                            cx,
                                        );
                                    }
                                    TouchPhase::Ended | TouchPhase::Cancelled => {
                                        CLAIMED_SLIDER.with(|claimed| {
                                            if claimed.get() == Some(id) {
                                                claimed.set(None);
                                            }
                                        });
                                        SLIDER_ACTIVE.with(|active| active.set(false));
                                        cx.refresh_windows();
                                    }
                                    TouchPhase::Moved => {}
                                }
                            },
                        );
                    },
                )
                .absolute()
                .size_full(),
            )
        });

    div()
        .w_full()
        .on_children_prepainted(move |children, _window, _cx| {
            if let Some(rect) = children.first() {
                bounds.set(*rect);
            }
        })
        .child(control)
        .into_any_element()
}
