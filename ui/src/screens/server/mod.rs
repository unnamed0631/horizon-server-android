pub mod backups;
pub mod console;
pub mod metrics;
pub mod overview;

use gpui::{div, prelude::*, px, AnyElement, IntoElement, Window};

use horizon_core::nav::{Route, ServerTab};
use horizon_core::status;

use crate::app::HorizonApp;
use crate::components::{back_button_plain, icon_button, server_nav, top_bar, Icon, IconButtonTone};
use crate::theme;

pub fn render(
    app: &mut HorizonApp,
    slug: &str,
    tab: ServerTab,
    window: &mut Window,
    cx: &mut gpui::Context<HorizonApp>,
) -> AnyElement {
    if app.server.as_ref().map(|server| server.slug.as_str()) != Some(slug) && app.server.is_none()
    {
        let card = app
            .app_state
            .servers
            .iter()
            .find(|card| card.slug == slug)
            .cloned();
        app.server = Some(horizon_core::model::ServerState {
            slug: slug.into(),
            state: card
                .as_ref()
                .map(|card| card.state.clone())
                .unwrap_or_else(|| "OFFLINE".into()),
            detail: card
                .as_ref()
                .map(|card| card.detail.clone())
                .unwrap_or_default(),
            motd: card
                .as_ref()
                .map(|card| card.motd.clone())
                .unwrap_or_default(),
            port: card.as_ref().map(|card| card.port).unwrap_or(0),
            panel_port: 0,
            memory_limit_mb: card.as_ref().map(|card| card.memory_limit_mb).unwrap_or(0),
            idle_minutes: 0,
            idle_seconds_left: card
                .as_ref()
                .map(|card| card.idle_seconds_left)
                .unwrap_or(-1),
            players: card.as_ref().map(|card| card.players).unwrap_or(-1),
            max_players: card.as_ref().map(|card| card.max_players).unwrap_or(0),
            connections: 0,
            tps: None,
            cpu: None,
            mspt_avg: None,
            mspt_p95: None,
            chunks: -1,
            rss: card.as_ref().map(|card| card.rss).unwrap_or(0),
            uptime_seconds: card.as_ref().map(|card| card.uptime_seconds).unwrap_or(0),
            paused: false,
        });
    }
    let server = app.server.clone().unwrap_or_default();
    let name = app.server_name(slug);
    let subtitle = status::label(&server.state).to_string();
    let tone = theme::state_tone(&server.state);
    let config_slug = slug.to_string();
    let back = back_button_plain("server-back")
        .on_click(cx.listener(|this, _, _, cx| {
            this.back(cx);
        }))
        .into_any();
    let gear = icon_button("server-config", Icon::Settings, IconButtonTone::AccentSoft)
        .aria_label("Server options")
        .on_click(cx.listener(move |this, _, _, cx| {
            this.go(
                Route::Config {
                    slug: config_slug.clone(),
                    return_tab: tab,
                },
                cx,
            );
        }))
        .into_any();

    let body = match tab {
        ServerTab::Overview => overview::render(app, &server, window, cx),
        ServerTab::Console => console::render(app, slug, window, cx),
        ServerTab::Metrics => metrics::render(app, slug, window, cx),
        ServerTab::Backups => backups::render(app, slug, window, cx),
    };

    let nav_entity = cx.entity().downgrade();
    let nav_slug = slug.to_string();
    let nav = server_nav(tab, move |selected, window, cx| {
        let slug = nav_slug.clone();
        nav_entity
            .update(cx, |this, cx| {
                this.nav.replace(Route::Server {
                    slug,
                    tab: selected,
                });
                this.log_follow = true;
                this.log_rearm = true;
                this.refresh_now(window, cx);
                cx.notify();
            })
            .ok();
    });

    div()
        .flex()
        .flex_col()
        .size_full()
        .child(top_bar(name, subtitle, tone, Some(back), Some(gear)))
        .child(
            div()
                .flex_1()
                .min_h(px(0.0))
                .flex()
                .flex_col()
                .child(body),
        )
        .child(nav)
        .into_any_element()
}
