use crate::model::{AppState, LogBatch, MetricsSnapshot, ServerState, StorageSnapshot};
use crate::backups::BackupList;
use crate::config::ConfigSnapshot;
use crate::files::{DirListing, FileText};
use crate::mods::{InstalledList, ModSearch};
use serde_json::Value;

pub type BackendResult<T> = Result<T, String>;

pub trait Backend: Send + Sync + 'static {
    fn app_state(&self) -> BackendResult<AppState>;
    fn server_state(&self, slug: &str) -> BackendResult<ServerState>;
    fn config(&self, slug: &str) -> BackendResult<ConfigSnapshot>;
    fn backups(&self, slug: &str) -> BackendResult<BackupList>;
    fn files(&self, slug: &str, path: &str) -> BackendResult<DirListing>;
    fn read_file(&self, slug: &str, path: &str) -> BackendResult<FileText>;
    fn installed_mods(&self, slug: &str) -> BackendResult<InstalledList>;
    fn search_mods(
        &self,
        slug: &str,
        query: &str,
        source: &str,
        kind: &str,
        offset: i32,
    ) -> BackendResult<ModSearch>;
    fn registry_mods(&self, slug: &str, query: &str) -> BackendResult<ModSearch>;
    fn logs(&self, slug: &str, since: u64) -> BackendResult<LogBatch>;
    fn metrics(&self, slug: &str) -> BackendResult<MetricsSnapshot>;
    fn storage(&self, slug: &str) -> BackendResult<StorageSnapshot>;
    fn call(&self, method: &str, args: Value) -> BackendResult<Value>;
}
