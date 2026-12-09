use crate::model::ServerState;

pub fn label(state: &str) -> &'static str {
    match state {
        "INSTALLING" => "Installing",
        "STARTING" => "Starting",
        "ONLINE" => "Online",
        "PAUSED" => "Paused",
        "STOPPING" => "Stopping",
        "OFFLINE" => "Offline",
        "CRASHED" => "Crashed",
        "ERROR" => "Error",
        _ => "Unknown",
    }
}

pub fn is_up(state: &str) -> bool {
    matches!(state, "ONLINE" | "PAUSED")
}

pub fn can_start(state: &str) -> bool {
    matches!(state, "OFFLINE" | "CRASHED" | "ERROR")
}

pub fn can_stop(state: &str) -> bool {
    matches!(state, "ONLINE" | "PAUSED" | "STARTING")
}

pub fn can_restart(state: &str) -> bool {
    matches!(state, "ONLINE" | "PAUSED" | "CRASHED" | "ERROR")
}

pub fn primary_label(state: &str) -> &'static str {
    if can_stop(state) {
        "Stop"
    } else {
        "Start"
    }
}

pub fn detail_line(state: &ServerState) -> String {
    if state.state == "PAUSED" {
        return "Idle".into();
    }
    if state.detail.contains("Nobody online") {
        return "Idle".into();
    }
    if !state.detail.is_empty() {
        return state.detail.clone();
    }
    match state.state.as_str() {
        "CRASHED" => "The server stopped unexpectedly. Open the console for the last lines.".into(),
        "ERROR" => "The server could not run. Open the console for the reason.".into(),
        _ => String::new(),
    }
}

pub fn card_detail(card: &crate::model::ServerCard) -> String {
    if card.state == "PAUSED" {
        return "Idle".into();
    }
    if card.detail.contains("Nobody online") {
        return "Idle".into();
    }
    if card.state == "ONLINE" && card.players == 0 {
        return "Idle".into();
    }
    if card.detail.is_empty() {
        if card.players >= 0 {
            format!("{} / {} players", card.players, card.max_players)
        } else {
            "No players".into()
        }
    } else {
        card.detail.clone()
    }
}

pub fn idle_line(state: &ServerState) -> Option<String> {
    if state.idle_seconds_left < 0 {
        return None;
    }
    let seconds = state.idle_seconds_left;
    let minutes = seconds / 60;
    let rest = seconds % 60;
    Some(format!(
        "Stops after {}m {:02}s with nobody online",
        minutes, rest
    ))
}

pub fn metric(value: Option<f64>, unit: &str) -> String {
    match value {
        Some(value) if value.is_finite() => {
            if unit.is_empty() {
                format!("{value:.1}")
            } else {
                format!("{value:.1}{unit}")
            }
        }
        _ => "-".into(),
    }
}

pub fn whole_metric(value: Option<f64>) -> String {
    match value {
        Some(value) if value.is_finite() => format!("{value:.0}"),
        _ => "-".into(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn state(name: &str) -> ServerState {
        ServerState {
            state: name.into(),
            idle_seconds_left: -1,
            ..Default::default()
        }
    }

    #[test]
    fn labels_cover_all_states() {
        for (name, expected) in [
            ("INSTALLING", "Installing"),
            ("STARTING", "Starting"),
            ("ONLINE", "Online"),
            ("PAUSED", "Paused"),
            ("STOPPING", "Stopping"),
            ("OFFLINE", "Offline"),
            ("CRASHED", "Crashed"),
            ("ERROR", "Error"),
        ] {
            assert_eq!(label(name), expected);
        }
    }

    #[test]
    fn actions_match_state() {
        assert!(can_start("OFFLINE"));
        assert!(!can_start("ONLINE"));
        assert!(can_stop("ONLINE"));
        assert!(can_stop("STARTING"));
        assert!(can_restart("CRASHED"));
        assert_eq!(primary_label("OFFLINE"), "Start");
        assert_eq!(primary_label("ONLINE"), "Stop");
    }

    #[test]
    fn nan_metrics_render_as_dash() {
        assert_eq!(metric(None, ""), "-");
        assert_eq!(metric(Some(f64::NAN), ""), "-");
        assert_eq!(metric(Some(20.0), ""), "20.0");
        assert_eq!(whole_metric(Some(19.9)), "20");
    }

    #[test]
    fn idle_line_formats_minutes_and_seconds() {
        let mut s = state("ONLINE");
        assert!(idle_line(&s).is_none());
        s.idle_seconds_left = 125;
        assert_eq!(
            idle_line(&s).unwrap(),
            "Stops after 2m 05s with nobody online"
        );
    }

    #[test]
    fn paused_and_idle_are_short() {
        let mut s = state("PAUSED");
        assert_eq!(detail_line(&s), "Idle");
        s = state("ONLINE");
        s.detail = "Nobody online; the engine is paused".into();
        assert_eq!(detail_line(&s), "Idle");
    }

    #[test]
    fn crashed_state_has_a_reason() {
        let s = state("CRASHED");
        assert!(detail_line(&s).contains("stopped unexpectedly"));
    }
}
