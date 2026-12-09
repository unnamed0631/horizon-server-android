use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct Envelope<T> {
    pub ok: bool,
    #[serde(default)]
    pub error: String,
    pub value: Option<T>,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct AppState {
    pub version: String,
    pub installed: bool,
    pub installing: bool,
    pub setup_status: String,
    pub setup_error: String,
    pub setup_progress: i32,
    pub selected_version: String,
    pub default_memory_mb: i32,
    pub max_memory_mb: i32,
    pub device_total_bytes: u64,
    pub device_free_bytes: u64,
    #[serde(default)]
    pub lan_address: String,
    #[serde(default)]
    pub any_server_running: bool,
    #[serde(default)]
    pub network: String,
    pub versions: Vec<VersionEntry>,
    pub servers: Vec<ServerCard>,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct VersionEntry {
    pub id: String,
    pub label: String,
    pub download_bytes: u64,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ServerCard {
    pub slug: String,
    pub name: String,
    pub state: String,
    pub detail: String,
    #[serde(default)]
    pub motd: String,
    pub players: i32,
    pub max_players: i32,
    pub port: i32,
    #[serde(default)]
    pub rss: u64,
    #[serde(default)]
    pub memory_limit_mb: i32,
    #[serde(default)]
    pub uptime_seconds: u64,
    #[serde(default = "default_neg_one_i64")]
    pub idle_seconds_left: i64,
    pub starting: bool,
    pub stopping: bool,
    pub installing: bool,
}

fn default_neg_one_i64() -> i64 {
    -1
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ServerState {
    pub slug: String,
    pub state: String,
    pub detail: String,
    pub motd: String,
    pub port: i32,
    pub panel_port: i32,
    pub memory_limit_mb: i32,
    pub idle_minutes: i32,
    pub idle_seconds_left: i64,
    pub players: i32,
    pub max_players: i32,
    pub connections: i32,
    pub tps: Option<f64>,
    pub cpu: Option<f64>,
    pub mspt_avg: Option<f64>,
    pub mspt_p95: Option<f64>,
    pub chunks: i32,
    pub rss: u64,
    pub uptime_seconds: u64,
    pub paused: bool,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
pub struct LogBatch {
    pub first: u64,
    pub seq: u64,
    pub lines: Vec<String>,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct MetricsSnapshot {
    pub window_seconds: u64,
    pub samples: Vec<Sample>,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Sample {
    pub t: u64,
    pub tps: Option<f64>,
    pub mspt: Option<f64>,
    pub mspt_p95: Option<f64>,
    pub players: Option<f64>,
    pub rss: u64,
    pub cpu: Option<f64>,
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct StorageSnapshot {
    pub game_bytes: u64,
    pub world_bytes: u64,
    pub backups_bytes: u64,
    pub logs_bytes: u64,
    pub other_bytes: u64,
    pub free_bytes: u64,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_app_state_and_nullable_metrics() {
        let json = r#"{
            "ok": true,
            "error": "",
            "value": {
                "version": "0.11",
                "installed": true,
                "installing": false,
                "setupStatus": "",
                "setupError": "",
                "setupProgress": -1,
                "selectedVersion": "26.3",
                "defaultMemoryMb": 2048,
                "maxMemoryMb": 4096,
                "deviceTotalBytes": 8000000000,
                "deviceFreeBytes": 3000000000,
                "lanAddress": "192.168.1.4",
                "anyServerRunning": true,
                "versions": [
                    { "id": "26.3", "label": "26.3", "downloadBytes": 157286400 }
                ],
                "servers": [
                    {
                        "slug": "alpha",
                        "name": "Alpha",
                        "state": "ONLINE",
                        "detail": "Serving players",
                        "players": 1,
                        "maxPlayers": 20,
                        "port": 25565,
                        "starting": false,
                        "stopping": false,
                        "installing": false
                    },
                    {
                        "slug": "beta",
                        "name": "Beta",
                        "state": "OFFLINE",
                        "detail": "",
                        "players": -1,
                        "maxPlayers": 20,
                        "port": 25566,
                        "starting": false,
                        "stopping": false,
                        "installing": false
                    }
                ]
            }
        }"#;
        let env: Envelope<AppState> = serde_json::from_str(json).unwrap();
        assert!(env.ok);
        let app = env.value.unwrap();
        assert_eq!(app.servers.len(), 2);
        assert!(app.any_server_running);

        let s1: ServerState = serde_json::from_str(
            r#"{
                "slug": "alpha", "state": "ONLINE", "detail": "", "motd": "Hi",
                "port": 25565, "panelPort": 8130, "memoryLimitMb": 2048,
                "idleMinutes": 0, "idleSecondsLeft": -1, "players": 1, "maxPlayers": 20,
                "connections": 1, "tps": 20.0, "cpu": 12.5, "msptAvg": 4.1, "msptP95": 7.8,
                "chunks": 289, "rss": 734003200, "uptimeSeconds": 3600, "paused": false
            }"#,
        )
        .unwrap();
        assert_eq!(s1.tps, Some(20.0));

        let s2: ServerState = serde_json::from_str(
            r#"{
                "slug": "beta", "state": "OFFLINE", "detail": "", "motd": "",
                "port": 25566, "panelPort": 8131, "memoryLimitMb": 2048,
                "idleMinutes": 0, "idleSecondsLeft": -1, "players": -1, "maxPlayers": 20,
                "connections": 0, "tps": null, "cpu": null, "msptAvg": null, "msptP95": null,
                "chunks": -1, "rss": 0, "uptimeSeconds": 0, "paused": false
            }"#,
        )
        .unwrap();
        assert_eq!(s2.tps, None);
    }

    #[test]
    fn parses_metrics_and_storage_snapshots() {
        let m: MetricsSnapshot = serde_json::from_str(
            r#"{
                "windowSeconds": 600,
                "samples": [
                    { "t": 1, "tps": 20.0, "mspt": 4.1, "msptP95": 7.0, "players": 1, "rss": 734003200, "cpu": null }
                ]
            }"#,
        )
        .unwrap();
        assert_eq!(m.window_seconds, 600);
        assert_eq!(m.samples[0].cpu, None);

        let st: StorageSnapshot = serde_json::from_str(
            r#"{ "gameBytes": 1, "worldBytes": 2, "backupsBytes": 3, "logsBytes": 4, "otherBytes": 5, "freeBytes": 6 }"#,
        )
        .unwrap();
        assert_eq!(st.free_bytes, 6);
    }
}
