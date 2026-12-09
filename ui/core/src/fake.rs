use crate::backend::{Backend, BackendResult};
use crate::backups::BackupList;
use crate::config::ConfigSnapshot;
use crate::files::{DirListing, FileText};
use crate::mods::{InstalledList, ModSearch};
use crate::model::{
    AppState, LogBatch, MetricsSnapshot, ServerState, StorageSnapshot,
};
use serde_json::Value;
use std::collections::HashMap;
use std::sync::Mutex;

pub struct FakeBackend {
    state: Mutex<FakeState>,
}

struct FakeState {
    app: AppState,
    servers: HashMap<String, ServerState>,
    logs: HashMap<String, LogBatch>,
    metrics: HashMap<String, MetricsSnapshot>,
    storage: HashMap<String, StorageSnapshot>,
    calls: Vec<(String, Value)>,
}

impl FakeBackend {
    pub fn new(app: AppState) -> Self {
        Self {
            state: Mutex::new(FakeState {
                app,
                servers: HashMap::new(),
                logs: HashMap::new(),
                metrics: HashMap::new(),
                storage: HashMap::new(),
                calls: Vec::new(),
            }),
        }
    }

    pub fn with_server(self, state: ServerState) -> Self {
        self.state
            .lock()
            .unwrap()
            .servers
            .insert(state.slug.clone(), state);
        self
    }

    pub fn with_logs(self, slug: &str, lines: Vec<String>) -> Self {
        let seq = lines.len() as u64 + 1;
        self.state.lock().unwrap().logs.insert(
            slug.to_string(),
            LogBatch {
                first: 1,
                seq,
                lines,
            },
        );
        self
    }

    pub fn calls(&self) -> Vec<(String, Value)> {
        self.state.lock().unwrap().calls.clone()
    }
}

impl Backend for FakeBackend {
    fn app_state(&self) -> BackendResult<AppState> {
        Ok(self.state.lock().unwrap().app.clone())
    }

    fn server_state(&self, slug: &str) -> BackendResult<ServerState> {
        let guard = self.state.lock().unwrap();
        if let Some(state) = guard.servers.get(slug) {
            return Ok(state.clone());
        }
        guard
            .app
            .servers
            .iter()
            .find(|card| card.slug == slug)
            .map(|card| ServerState {
                slug: card.slug.clone(),
                state: card.state.clone(),
                detail: card.detail.clone(),
                motd: card.motd.clone(),
                port: card.port,
                panel_port: 8130,
                memory_limit_mb: card.memory_limit_mb,
                idle_minutes: 0,
                idle_seconds_left: card.idle_seconds_left,
                players: card.players,
                max_players: card.max_players,
                connections: 0,
                tps: Some(20.0),
                cpu: Some(4.0),
                mspt_avg: Some(3.0),
                mspt_p95: Some(5.0),
                chunks: 100,
                rss: card.rss,
                uptime_seconds: card.uptime_seconds,
                paused: card.state == "PAUSED",
            })
            .ok_or_else(|| format!("unknown server: {slug}"))
    }

    fn config(&self, slug: &str) -> BackendResult<ConfigSnapshot> {
        let guard = self.state.lock().unwrap();
        let card = guard
            .app
            .servers
            .iter()
            .find(|card| card.slug == slug)
            .ok_or_else(|| format!("unknown server: {slug}"))?;
        Ok(ConfigSnapshot {
            draft: crate::config::ConfigDraft {
                world_name: "world".into(),
                seed: String::new(),
                mode: "survival".into(),
                difficulty: "normal".into(),
                hardcore: false,
                motd: card.motd.clone(),
                port: card.port,
                max_players: card.max_players.max(20),
                online_mode: false,
                whitelist: true,
                idle_stop_minutes: 0,
                view_distance: 10,
                simulation_distance: 10,
                low_memory: false,
                memory_mb: card.memory_limit_mb.max(2048),
                pack_url: String::new(),
                require_pack: false,
            },
            running: card.state == "ONLINE" || card.state == "PAUSED",
            pack_local: false,
            max_memory_mb: guard.app.max_memory_mb,
            min_memory_mb: 512,
            memory_step_mb: 128,
            device_free_bytes: guard.app.device_free_bytes,
        })
    }

    fn backups(&self, _slug: &str) -> BackendResult<BackupList> {
        Ok(BackupList::default())
    }

    fn files(&self, _slug: &str, path: &str) -> BackendResult<DirListing> {
        Ok(DirListing {
            path: path.to_string(),
            ..Default::default()
        })
    }

    fn read_file(&self, _slug: &str, _path: &str) -> BackendResult<FileText> {
        Ok(FileText::default())
    }

    fn installed_mods(&self, _slug: &str) -> BackendResult<InstalledList> {
        Ok(InstalledList::default())
    }

    fn search_mods(
        &self,
        _slug: &str,
        _query: &str,
        _source: &str,
        _kind: &str,
        _offset: i32,
    ) -> BackendResult<ModSearch> {
        Ok(ModSearch::default())
    }

    fn registry_mods(&self, _slug: &str, _query: &str) -> BackendResult<ModSearch> {
        Ok(ModSearch::default())
    }

    fn logs(&self, slug: &str, _since: u64) -> BackendResult<LogBatch> {        Ok(self
            .state
            .lock()
            .unwrap()
            .logs
            .get(slug)
            .cloned()
            .unwrap_or(LogBatch {
                first: 1,
                seq: 1,
                lines: Vec::new(),
            }))
    }

    fn metrics(&self, slug: &str) -> BackendResult<MetricsSnapshot> {
        Ok(self
            .state
            .lock()
            .unwrap()
            .metrics
            .get(slug)
            .cloned()
            .unwrap_or_default())
    }

    fn storage(&self, slug: &str) -> BackendResult<StorageSnapshot> {
        Ok(self
            .state
            .lock()
            .unwrap()
            .storage
            .get(slug)
            .cloned()
            .unwrap_or_default())
    }

    fn call(&self, method: &str, args: Value) -> BackendResult<Value> {
        self.state
            .lock()
            .unwrap()
            .calls
            .push((method.to_string(), args));
        Ok(Value::Null)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn records_action_calls_in_order() {
        let backend = FakeBackend::new(AppState::default());
        backend.call("start", json!({ "slug": "default" })).unwrap();
        backend
            .call("sendCommand", json!({ "slug": "default", "command": "list" }))
            .unwrap();
        backend.call("stop", json!({ "slug": "default" })).unwrap();

        let recorded: Vec<String> = backend.calls().into_iter().map(|(m, _)| m).collect();
        assert_eq!(recorded, vec!["start", "sendCommand", "stop"]);
    }
}
