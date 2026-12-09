use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub enum Route {
    Servers,
    Settings,
    NewServer,
    FilesRoot,
    Server { slug: String, tab: ServerTab },
    Config { slug: String, return_tab: ServerTab },
    Files { slug: String },
    Mods { slug: String },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ServerTab {
    Overview,
    Console,
    Metrics,
    Backups,
}

impl ServerTab {
    pub fn label(self) -> &'static str {
        match self {
            ServerTab::Overview => "Overview",
            ServerTab::Console => "Console",
            ServerTab::Metrics => "Metrics",
            ServerTab::Backups => "Backups",
        }
    }

    pub fn index(self) -> usize {
        match self {
            ServerTab::Overview => 0,
            ServerTab::Console => 1,
            ServerTab::Metrics => 2,
            ServerTab::Backups => 3,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum BackAction {
    Handled,
    Exit,
}

#[derive(Debug, Clone)]
pub struct Nav {
    stack: Vec<Route>,
    current: Route,
}

impl Default for Nav {
    fn default() -> Self {
        Self {
            stack: Vec::new(),
            current: Route::Servers,
        }
    }
}

impl Nav {
    pub fn current(&self) -> &Route {
        &self.current
    }

    pub fn push(&mut self, route: Route) {
        self.stack.push(self.current.clone());
        self.current = route;
    }

    pub fn replace(&mut self, route: Route) {
        self.current = route;
    }

    pub fn back(&mut self) -> BackAction {
        if let Some(previous) = self.stack.pop() {
            self.current = previous;
            return BackAction::Handled;
        }
        if self.current != Route::Servers {
            self.current = Route::Servers;
            return BackAction::Handled;
        }
        BackAction::Exit
    }

    pub fn reset(&mut self, route: Route) {
        self.stack.clear();
        self.current = route;
    }

    pub fn can_go_back(&self) -> bool {
        !self.stack.is_empty() || self.current != Route::Servers
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn server(slug: &str) -> Route {
        Route::Server {
            slug: slug.into(),
            tab: ServerTab::Overview,
        }
    }

    #[test]
    fn starts_at_servers_and_exits_there() {
        let mut nav = Nav::default();
        assert_eq!(nav.current(), &Route::Servers);
        assert_eq!(nav.back(), BackAction::Exit);
    }

    #[test]
    fn push_and_back_keep_history() {
        let mut nav = Nav::default();
        nav.push(server("alpha"));
        nav.push(Route::Config {
            slug: "alpha".into(),
            return_tab: ServerTab::Overview,
        });
        assert!(nav.can_go_back());
        assert_eq!(nav.back(), BackAction::Handled);
        assert_eq!(nav.current(), &server("alpha"));
        assert_eq!(nav.back(), BackAction::Handled);
        assert_eq!(nav.current(), &Route::Servers);
        assert_eq!(nav.back(), BackAction::Exit);
    }

    #[test]
    fn replace_does_not_grow_the_stack() {
        let mut nav = Nav::default();
        nav.push(server("alpha"));
        nav.replace(Route::Server {
            slug: "alpha".into(),
            tab: ServerTab::Console,
        });
        assert_eq!(nav.back(), BackAction::Handled);
        assert_eq!(nav.current(), &Route::Servers);
    }

    #[test]
    fn reset_clears_history() {
        let mut nav = Nav::default();
        nav.push(server("alpha"));
        nav.push(Route::Files {
            slug: "alpha".into(),
        });
        nav.reset(Route::Servers);
        assert_eq!(nav.back(), BackAction::Exit);
    }
}
