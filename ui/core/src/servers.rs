use crate::model::{AppState, ServerCard};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum ServerSort {
    #[default]
    Name,
    Status,
}

fn status_rank(state: &str) -> u8 {
    match state {
        "CRASHED" | "ERROR" => 0,
        "ONLINE" | "PAUSED" => 1,
        "STARTING" | "STOPPING" | "INSTALLING" => 2,
        _ => 3,
    }
}

pub fn filtered_servers<'a>(
    state: &'a AppState,
    query: &str,
    sort: ServerSort,
) -> Vec<&'a ServerCard> {
    let needle = query.trim().to_lowercase();
    let mut servers: Vec<&ServerCard> = state
        .servers
        .iter()
        .filter(|server| {
            needle.is_empty()
                || server.name.to_lowercase().contains(&needle)
                || server.slug.to_lowercase().contains(&needle)
        })
        .collect();
    match sort {
        ServerSort::Name => {
            servers.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
        }
        ServerSort::Status => servers.sort_by(|a, b| {
            status_rank(&a.state)
                .cmp(&status_rank(&b.state))
                .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
        }),
    }
    servers
}

pub fn visible_servers(state: &AppState) -> Vec<&ServerCard> {
    let mut servers: Vec<&ServerCard> = state.servers.iter().collect();
    servers.sort_by_key(|server| server.name.to_lowercase());
    servers
}

pub fn first_run(state: &AppState) -> bool {
    !state.installed && !state.installing
}

pub fn setup_note(state: &AppState) -> String {
    if state.installing {
        if state.setup_progress >= 0 {
            format!("Downloading game files: {}%", state.setup_progress)
        } else {
            state.setup_status.clone()
        }
    } else if !state.installed {
        "Game files are not installed. Download them once, then every server uses the copy.".into()
    } else {
        String::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::{AppState, ServerCard};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum ServerSort {
    #[default]
    Name,
    Status,
}

fn status_rank(state: &str) -> u8 {
    match state {
        "CRASHED" | "ERROR" => 0,
        "ONLINE" | "PAUSED" => 1,
        "STARTING" | "STOPPING" | "INSTALLING" => 2,
        _ => 3,
    }
}

pub fn filtered_servers<'a>(
    state: &'a AppState,
    query: &str,
    sort: ServerSort,
) -> Vec<&'a ServerCard> {
    let needle = query.trim().to_lowercase();
    let mut servers: Vec<&ServerCard> = state
        .servers
        .iter()
        .filter(|server| {
            needle.is_empty()
                || server.name.to_lowercase().contains(&needle)
                || server.slug.to_lowercase().contains(&needle)
        })
        .collect();
    match sort {
        ServerSort::Name => {
            servers.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
        }
        ServerSort::Status => servers.sort_by(|a, b| {
            status_rank(&a.state)
                .cmp(&status_rank(&b.state))
                .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
        }),
    }
    servers
}

    fn card(name: &str, slug: &str) -> ServerCard {
        ServerCard {
            name: name.into(),
            slug: slug.into(),
            ..Default::default()
        }
    }

    #[test]
    fn search_matches_name_and_slug() {
        let state = AppState {
            servers: vec![card("Alpha", "alpha-one"), card("Beta", "beta")],
            ..Default::default()
        };
        assert_eq!(filtered_servers(&state, "alpha", ServerSort::Name).len(), 1);
        assert_eq!(filtered_servers(&state, "beta", ServerSort::Name).len(), 1);
        assert_eq!(filtered_servers(&state, "", ServerSort::Name).len(), 2);
    }

    #[test]
    fn status_sort_puts_attention_first() {
        let mut crashed = card("Zeta", "z");
        crashed.state = "CRASHED".into();
        let mut online = card("Alpha", "a");
        online.state = "ONLINE".into();
        let state = AppState {
            servers: vec![online, crashed],
            ..Default::default()
        };
        let names: Vec<_> = filtered_servers(&state, "", ServerSort::Status)
            .into_iter()
            .map(|server| server.name.as_str())
            .collect();
        assert_eq!(names, ["Zeta", "Alpha"]);
    }

    #[test]
    fn servers_sort_by_name_ignoring_case() {
        let state = AppState {
            servers: vec![card("zeta", "z"), card("Alpha", "a"), card("beta", "b")],
            ..Default::default()
        };
        let names: Vec<_> = visible_servers(&state)
            .into_iter()
            .map(|s| s.name.as_str())
            .collect();
        assert_eq!(names, ["Alpha", "beta", "zeta"]);
    }

    #[test]
    fn first_run_only_before_install() {
        let mut state = AppState::default();
        assert!(first_run(&state));
        state.installing = true;
        assert!(!first_run(&state));
        state.installing = false;
        state.installed = true;
        assert!(!first_run(&state));
    }

    #[test]
    fn setup_note_shows_progress() {
        let mut state = AppState {
            installing: true,
            setup_progress: 42,
            ..Default::default()
        };
        assert!(setup_note(&state).contains("42%"));
        state.setup_progress = -1;
        state.setup_status = "Fetching".into();
        assert_eq!(setup_note(&state), "Fetching");
    }
}
