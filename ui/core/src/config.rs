use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfigDraft {
    pub world_name: String,
    pub seed: String,
    pub mode: String,
    pub difficulty: String,
    pub hardcore: bool,
    pub motd: String,
    pub port: i32,
    pub max_players: i32,
    pub online_mode: bool,
    pub whitelist: bool,
    pub idle_stop_minutes: i32,
    pub view_distance: i32,
    pub simulation_distance: i32,
    pub low_memory: bool,
    pub memory_mb: i32,
    pub pack_url: String,
    pub require_pack: bool,
}

impl Default for ConfigDraft {
    fn default() -> Self {
        Self {
            world_name: "world".into(),
            seed: String::new(),
            mode: "survival".into(),
            difficulty: "normal".into(),
            hardcore: false,
            motd: String::new(),
            port: 25565,
            max_players: 20,
            online_mode: false,
            whitelist: true,
            idle_stop_minutes: 0,
            view_distance: 10,
            simulation_distance: 10,
            low_memory: false,
            memory_mb: 2048,
            pack_url: String::new(),
            require_pack: false,
        }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfigSnapshot {
    #[serde(flatten)]
    pub draft: ConfigDraft,
    pub running: bool,
    pub pack_local: bool,
    pub max_memory_mb: i32,
    pub min_memory_mb: i32,
    pub memory_step_mb: i32,
    pub device_free_bytes: u64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Limits {
    pub max_memory_mb: i32,
    pub min_memory_mb: i32,
    pub memory_step_mb: i32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Field {
    Port,
    MaxPlayers,
    Idle,
    Memory,
    WorldName,
    View,
    Sim,
}

pub fn validate_port(port: i32, used: &[i32]) -> Option<String> {
    if !(1..=65535).contains(&port) {
        return Some("Use a port from 1 to 65535.".into());
    }
    if used.contains(&port) {
        return Some("Another server already uses this port.".into());
    }
    None
}

pub fn clamp_memory(mb: i32, limits: &Limits) -> i32 {
    let stepped =
        ((mb + limits.memory_step_mb / 2) / limits.memory_step_mb) * limits.memory_step_mb;
    stepped.clamp(limits.min_memory_mb, limits.max_memory_mb)
}

pub fn validate(draft: &ConfigDraft, limits: &Limits) -> Vec<(Field, String)> {
    let mut errors = Vec::new();
    if draft.world_name.trim().is_empty() {
        errors.push((Field::WorldName, "Give the world folder a name.".into()));
    } else if draft.world_name.contains('/') || draft.world_name.contains('\\') {
        errors.push((
            Field::WorldName,
            "The world folder cannot contain slashes.".into(),
        ));
    }
    if !(1..=65535).contains(&draft.port) {
        errors.push((Field::Port, "Use a port from 1 to 65535.".into()));
    }
    if !(1..=100).contains(&draft.max_players) {
        errors.push((Field::MaxPlayers, "Use 1 to 100 players.".into()));
    }
    if !(0..=10080).contains(&draft.idle_stop_minutes) {
        errors.push((Field::Idle, "Use 0 to 10080 minutes.".into()));
    }
    if !(2..=32).contains(&draft.view_distance) {
        errors.push((Field::View, "Use 2 to 32 chunks.".into()));
    }
    if !(2..=32).contains(&draft.simulation_distance) {
        errors.push((Field::Sim, "Use 2 to 32 chunks.".into()));
    }
    if draft.memory_mb < limits.min_memory_mb || draft.memory_mb > limits.max_memory_mb {
        errors.push((
            Field::Memory,
            format!(
                "Use {} to {} MB on this phone.",
                limits.min_memory_mb, limits.max_memory_mb
            ),
        ));
    } else if draft.memory_mb % limits.memory_step_mb != 0 {
        errors.push((
            Field::Memory,
            format!("Use steps of {} MB.", limits.memory_step_mb),
        ));
    }
    errors
}

pub fn memory_warning(device_free_bytes: u64, memory_mb: i32) -> Option<String> {
    let left = device_free_bytes.saturating_sub(memory_mb as u64 * 1_048_576);
    if left < 500 * 1_048_576 {
        Some("This leaves less than 500 MB free on the phone.".into())
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn limits() -> Limits {
        Limits {
            max_memory_mb: 4096,
            min_memory_mb: 512,
            memory_step_mb: 128,
        }
    }

    fn draft() -> ConfigDraft {
        ConfigDraft {
            world_name: "world".into(),
            seed: String::new(),
            mode: "survival".into(),
            difficulty: "normal".into(),
            hardcore: false,
            motd: "Hi".into(),
            port: 25565,
            max_players: 20,
            online_mode: false,
            whitelist: true,
            idle_stop_minutes: 0,
            view_distance: 10,
            simulation_distance: 10,
            low_memory: false,
            memory_mb: 2048,
            pack_url: String::new(),
            require_pack: false,
        }
    }

    #[test]
    fn a_normal_draft_has_no_errors() {
        assert!(validate(&draft(), &limits()).is_empty());
    }

    #[test]
    fn creation_defaults_validate_and_serialize_for_the_bridge() {
        let mut defaults = ConfigDraft::default();
        defaults.memory_mb = 2048;
        assert!(validate(&defaults, &limits()).is_empty());
        let json = serde_json::to_value(&defaults).unwrap();
        assert_eq!(json["worldName"], "world");
        assert_eq!(json["maxPlayers"], 20);
        assert_eq!(json["memoryMb"], 2048);
        assert!(json.get("packUrl").is_some());
    }

    #[test]
    fn each_field_reports_its_own_error() {
        let mut bad = draft();
        bad.world_name = "a/b".into();
        bad.port = 0;
        bad.max_players = 101;
        bad.idle_stop_minutes = -1;
        bad.view_distance = 1;
        bad.simulation_distance = 33;
        bad.memory_mb = 100;
        let errors = validate(&bad, &limits());
        for field in [
            Field::WorldName,
            Field::Port,
            Field::MaxPlayers,
            Field::Idle,
            Field::View,
            Field::Sim,
            Field::Memory,
        ] {
            assert!(errors.iter().any(|(f, _)| *f == field), "missing {field:?}");
        }
    }

    #[test]
    fn memory_is_clamped_and_stepped() {
        let l = limits();
        assert_eq!(clamp_memory(100, &l), 512);
        assert_eq!(clamp_memory(9999, &l), 4096);
        assert_eq!(clamp_memory(2050, &l), 2048);
        assert_eq!(clamp_memory(2180, &l), 2176);
    }

    #[test]
    fn port_must_be_free() {
        assert!(validate_port(25565, &[]).is_none());
        assert!(validate_port(25565, &[25565]).is_some());
        assert!(validate_port(0, &[]).is_some());
        assert!(validate_port(65536, &[]).is_some());
    }

    #[test]
    fn low_free_space_warns() {
        assert!(memory_warning(10_000_000_000, 2048).is_none());
        assert!(memory_warning(1_000_000_000, 2048).is_some());
    }
}
