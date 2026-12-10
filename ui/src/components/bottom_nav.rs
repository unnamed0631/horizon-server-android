use std::rc::Rc;

use gpui::{div, prelude::*, px, IntoElement, Window};

use crate::components::icons::{icon, Icon};
use crate::theme;
use horizon_core::nav::ServerTab;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MainTab {
    Servers,
    Console,
    Files,
    Settings,
}

pub struct NavItem {
    pub id: &'static str,
    pub label: &'static str,
    pub icon: Icon,
    pub active: bool,
}

fn nav_shell(children: Vec<gpui::AnyElement>) -> impl IntoElement {
    let mut row = div()
        .w_full()
        .h(px(66.0))
        .flex()
        .flex_row()
        .items_center()
        .justify_around()
        .px(px(8.0))
        .rounded(px(26.0))
        .bg(theme::color(theme::NAV_BG))
        .border_1()
        .border_color(theme::alpha(theme::BORDER, 0.65));

    for child in children {
        row = row.child(child);
    }

    div()
        .id("app-bottom-nav")
        .w_full()
        .flex_shrink_0()
        .px(px(theme::MARGIN))
        .pt(px(6.0))
        .pb(px(8.0))
        .child(row)
}

fn nav_item(item: NavItem, on_select: &Rc<dyn Fn(&'static str, &mut Window, &mut gpui::App)>) -> gpui::AnyElement {
    let handler = on_select.clone();
    let fg = if item.active {
        theme::color(theme::ACCENT)
    } else {
        theme::color(theme::NAV_ICON)
    };
    div()
        .id(item.id)
        .aria_label(item.label)
        .flex_1()
        .h(px(56.0))
        .flex()
        .items_center()
        .justify_center()
        .rounded(px(18.0))
        .active(|style| style.opacity(0.62))
        .child(icon(item.icon, fg, 25.0))
        .on_click(move |_event, window, cx| handler(item.id, window, cx))
        .into_any_element()
}

pub fn bottom_nav(
    items: Vec<NavItem>,
    on_select: impl Fn(&'static str, &mut Window, &mut gpui::App) + 'static,
) -> impl IntoElement {
    let on_select: Rc<dyn Fn(&'static str, &mut Window, &mut gpui::App)> = Rc::new(on_select);
    let children = items
        .into_iter()
        .map(|item| nav_item(item, &on_select))
        .collect();
    nav_shell(children)
}

pub fn server_nav(
    selected: ServerTab,
    on_select: impl Fn(ServerTab, &mut Window, &mut gpui::App) + 'static,
) -> impl IntoElement {
    let items = vec![
        NavItem {
            id: "nav-overview",
            label: "Overview",
            icon: Icon::Overview,
            active: selected == ServerTab::Overview,
        },
        NavItem {
            id: "nav-console",
            label: "Console",
            icon: Icon::Console,
            active: selected == ServerTab::Console,
        },
        NavItem {
            id: "nav-metrics",
            label: "Metrics",
            icon: Icon::Metrics,
            active: selected == ServerTab::Metrics,
        },
        NavItem {
            id: "nav-backups",
            label: "Backups",
            icon: Icon::Backups,
            active: selected == ServerTab::Backups,
        },
    ];
    bottom_nav(items, move |id, window, cx| {
        let tab = match id {
            "nav-overview" => ServerTab::Overview,
            "nav-console" => ServerTab::Console,
            "nav-metrics" => ServerTab::Metrics,
            _ => ServerTab::Backups,
        };
        on_select(tab, window, cx);
    })
}

pub fn main_nav(
    selected: MainTab,
    on_select: impl Fn(MainTab, &mut Window, &mut gpui::App) + 'static,
    on_add: impl Fn(&mut Window, &mut gpui::App) + 'static,
) -> impl IntoElement {
    let on_select: Rc<dyn Fn(&'static str, &mut Window, &mut gpui::App)> = Rc::new(move |id, window, cx| {
        let tab = match id {
            "main-console" => MainTab::Console,
            "main-files" => MainTab::Files,
            "main-settings" => MainTab::Settings,
            _ => MainTab::Servers,
        };
        on_select(tab, window, cx);
    });
    let on_add: Rc<dyn Fn(&mut Window, &mut gpui::App)> = Rc::new(on_add);

    let home = nav_item(
        NavItem {
            id: "main-servers",
            label: "Home",
            icon: Icon::Home,
            active: selected == MainTab::Servers,
        },
        &on_select,
    );
    let console = nav_item(
        NavItem {
            id: "main-console",
            label: "Console",
            icon: Icon::Window,
            active: selected == MainTab::Console,
        },
        &on_select,
    );
    let files = nav_item(
        NavItem {
            id: "main-files",
            label: "Files",
            icon: Icon::Folder,
            active: selected == MainTab::Files,
        },
        &on_select,
    );
    let settings = nav_item(
        NavItem {
            id: "main-settings",
            label: "Profile",
            icon: Icon::Profile,
            active: selected == MainTab::Settings,
        },
        &on_select,
    );

    let add_handler = on_add.clone();
    let add = div()
        .id("main-add")
        .aria_label("Create server")
        .flex_1()
        .h(px(56.0))
        .flex()
        .items_center()
        .justify_center()
        .active(|style| style.opacity(0.8))
        .child(
            div()
                .size(px(52.0))
                .flex()
                .items_center()
                .justify_center()
                .rounded_full()
                .bg(theme::color(theme::ACCENT))
                .child(icon(Icon::Plus, theme::color(theme::TEXT), 24.0)),
        )
        .on_click(move |_event, window, cx| add_handler(window, cx));

    nav_shell(vec![home, console, add.into_any_element(), files, settings])
}
