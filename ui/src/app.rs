use std::collections::{HashMap, HashSet};
use std::sync::Arc;

use gpui::{
    div, prelude::*, px, Animation, AnimationExt, Context, FocusHandle, IntoElement, Render,
    ScrollHandle, Window,
};
use gpui_mobile::components::material::TextField;
use horizon_core::backend::Backend;
use horizon_core::backups::BackupList;
use horizon_core::config::{ConfigDraft, ConfigSnapshot};
use horizon_core::files::{DirListing, FileText};
use horizon_core::logs::LogBuffer;
use horizon_core::model::{AppState, LogBatch, MetricsSnapshot, ServerState, StorageSnapshot};
use horizon_core::mods::{InstalledMod, ModResult};
use horizon_core::nav::{BackAction, Nav, Route, ServerTab};
use horizon_core::servers::ServerSort;
use std::time::Instant;

use crate::components::input;
use crate::components::{main_nav, server_nav, MainTab, Toast, ToastKind};
use crate::theme;

pub const TICK: std::time::Duration = std::time::Duration::from_millis(500);
const LIST_POLL_TICKS: u32 = 3;
const SERVER_POLL_TICKS: u32 = 2;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum FieldId {
    CreateName,
    CreatePort,
    CreateMemory,
    CreateWorld,
    CreateSeed,
    CreateMotd,
    CreatePlayers,
    CreateIdle,
    CreateView,
    CreateSim,
    CreatePackUrl,
    ConsoleCommand,
    ConfigName,
    ConfigWorld,
    ConfigSeed,
    ConfigMotd,
    ConfigPort,
    ConfigIdle,
    ConfigPlayers,
    ConfigView,
    ConfigSim,
    PackUrl,
    ServerQuery,
    FileQuery,
    FileRename,
    ModQuery,
}

impl FieldId {
    pub fn is_config(self) -> bool {
        matches!(
            self,
            FieldId::ConfigName
                | FieldId::ConfigWorld
                | FieldId::ConfigSeed
                | FieldId::ConfigMotd
                | FieldId::ConfigPort
                | FieldId::ConfigIdle
                | FieldId::ConfigPlayers
                | FieldId::ConfigView
                | FieldId::ConfigSim
                | FieldId::PackUrl
        )
    }

    pub fn keyboard(self) -> gpui_mobile::KeyboardType {
        match self {
            FieldId::CreatePort
            | FieldId::CreateMemory
            | FieldId::CreatePlayers
            | FieldId::CreateIdle
            | FieldId::CreateView
            | FieldId::CreateSim
            | FieldId::ConfigPort
            | FieldId::ConfigIdle
            | FieldId::ConfigPlayers
            | FieldId::ConfigView
            | FieldId::ConfigSim => gpui_mobile::KeyboardType::NumberPad,
            _ => gpui_mobile::KeyboardType::Default,
        }
    }
}

pub struct Fields {
    values: HashMap<FieldId, TextField>,
    pub focused: Option<FieldId>,
}

impl Default for Fields {
    fn default() -> Self {
        let mut values = HashMap::new();
        for id in [
            FieldId::CreateName,
            FieldId::CreatePort,
            FieldId::CreateMemory,
            FieldId::CreateWorld,
            FieldId::CreateSeed,
            FieldId::CreateMotd,
            FieldId::CreatePlayers,
            FieldId::CreateIdle,
            FieldId::CreateView,
            FieldId::CreateSim,
            FieldId::CreatePackUrl,
            FieldId::ConsoleCommand,
            FieldId::ConfigName,
            FieldId::ConfigWorld,
            FieldId::ConfigSeed,
            FieldId::ConfigMotd,
            FieldId::ConfigPort,
            FieldId::ConfigIdle,
            FieldId::ConfigPlayers,
            FieldId::ConfigView,
            FieldId::ConfigSim,
            FieldId::PackUrl,
            FieldId::ServerQuery,
            FieldId::FileQuery,
            FieldId::FileRename,
            FieldId::ModQuery,
        ] {
            values.insert(id, TextField::new(""));
        }
        Self {
            values,
            focused: None,
        }
    }
}

impl Fields {
    pub fn text(&self, id: FieldId) -> &str {
        self.values
            .get(&id)
            .map(|field| field.text.as_str())
            .unwrap_or("")
    }

    pub fn field(&self, id: FieldId) -> &TextField {
        &self.values[&id]
    }

    pub fn field_mut(&mut self, id: FieldId) -> &mut TextField {
        self.values.get_mut(&id).unwrap()
    }

    pub fn focus(&mut self, id: FieldId) {
        self.focused = Some(id);
        let field = self.field_mut(id);
        field.cursor = field.text.len();
        field.selection = None;
        input::install_text_callback();
        gpui_mobile::show_keyboard_with_type(id.keyboard());
    }

    pub fn blur(&mut self) {
        if self.focused.is_none() {
            return;
        }
        self.focused = None;
        gpui_mobile::hide_keyboard();
        gpui_mobile::set_text_input_callback(None);
    }

    pub fn set(&mut self, id: FieldId, text: impl Into<String>) {
        let field = self.field_mut(id);
        field.text = text.into();
        field.cursor = field.text.len();
        field.selection = None;
    }

    pub fn drain(&mut self, events: Vec<String>) {
        let Some(id) = self.focused else {
            return;
        };
        if let Some(field) = self.values.get_mut(&id) {
            input::apply_text(field, events);
        }
    }
}

enum RefreshJob {
    App,
    Server(String),
    Config(String),
    Backups(String),
    Logs(String, u64),
    Metrics(String),
    Storage(String),
}

enum RefreshResult {
    App(AppState),
    Server(ServerState),
    Config(ConfigSnapshot),
    Backups(BackupList),
    Logs(LogBatch),
    Metrics(MetricsSnapshot),
    Storage(StorageSnapshot),
}

impl RefreshJob {
    fn run(self, backend: &dyn Backend) -> Result<RefreshResult, String> {
        match self {
            RefreshJob::App => backend.app_state().map(RefreshResult::App),
            RefreshJob::Server(slug) => backend.server_state(&slug).map(RefreshResult::Server),
            RefreshJob::Config(slug) => backend.config(&slug).map(RefreshResult::Config),
            RefreshJob::Backups(slug) => backend.backups(&slug).map(RefreshResult::Backups),
            RefreshJob::Logs(slug, since) => backend.logs(&slug, since).map(RefreshResult::Logs),
            RefreshJob::Metrics(slug) => backend.metrics(&slug).map(RefreshResult::Metrics),
            RefreshJob::Storage(slug) => backend.storage(&slug).map(RefreshResult::Storage),
        }
    }
}

pub struct HorizonApp {
    pub backend: Arc<dyn Backend>,
    pub app_state: AppState,
    pub server: Option<ServerState>,
    pub nav: Nav,
    pub fields: Fields,
    pub toast: Option<Toast>,
    pub last_error: Option<String>,
    pub focus: FocusHandle,
    pub polling: bool,
    pub started: bool,
    pub poll_tick: u32,
    pub busy: HashSet<&'static str>,
    pub log_buffer: LogBuffer,
    pub log_seq: u64,
    pub log_follow: bool,
    pub log_rearm: bool,
    pub log_scroll: ScrollHandle,
    pub config_scroll: ScrollHandle,
    pub create_scroll: ScrollHandle,
    pub metrics: Option<MetricsSnapshot>,
    pub storage: Option<StorageSnapshot>,
    pub log_slug: Option<String>,
    pub create_memory_mb: i32,
    pub create_draft: ConfigDraft,
    pub delete_target: Option<String>,
    pub config: Option<ConfigSnapshot>,
    pub config_draft: Option<ConfigDraft>,
    pub config_dirty: bool,
    pub pick_pack: bool,
    pub backups: Option<BackupList>,
    pub backup_restore: Option<String>,
    pub backup_delete: Option<String>,
    pub files_slug: Option<String>,
    pub files_path: String,
    pub dir: Option<DirListing>,
    pub files_home: HashMap<String, DirListing>,
    pub files_home_loaded: bool,
    pub files_home_loading: bool,
    pub file_text: Option<FileText>,
    pub file_rename: Option<String>,
    pub file_delete: Option<String>,
    pub file_menu: Option<String>,
    pub pick_file: bool,
    pub pick_mod: bool,
    pub installed_mods: Vec<InstalledMod>,
    pub mod_results: Vec<ModResult>,
    pub mod_total: u64,
    pub mod_loading: bool,
    pub mod_error: Option<String>,
    pub mod_source: String,
    pub mod_kind: String,
    pub mod_offset: i32,
    pub mod_generation: u64,
    pub mod_details: Option<ModResult>,
    pub mod_loaded_slug: Option<String>,
    pub loaded: bool,
    pub last_refresh: Option<Instant>,
    pub server_sort: ServerSort,
    pub selected_server: Option<String>,
    pub confirm_discard: bool,
    pub toast_serial: u64,
}

impl HorizonApp {
    pub fn new(cx: &mut Context<Self>) -> Self {
        #[cfg(all(target_os = "android", not(feature = "emulator")))]
        let backend: Arc<dyn Backend> = Arc::new(crate::backend::jni::JniBackend::new());
        #[cfg(feature = "emulator")]
        let backend: Arc<dyn Backend> = emulator_backend();
        #[cfg(all(not(target_os = "android"), not(feature = "emulator")))]
        let backend: Arc<dyn Backend> = emulator_backend();
        if let Ok(value) = backend.call("getTheme", serde_json::json!({})) {
            if let Some(mode) = value.as_u64() {
                crate::theme::set_mode(mode as u8);
            }
        }
        let (app_state, loaded) = match backend.app_state() {
            Ok(state) => (state, true),
            Err(_) => (AppState::default(), false),
        };
        let default_memory_mb = app_state.default_memory_mb;
        Self {
            backend,
            app_state,
            server: None,
            nav: Nav::default(),
            fields: Fields::default(),
            toast: None,
            last_error: None,
            focus: cx.focus_handle(),
            polling: false,
            started: false,
            poll_tick: 0,
            busy: HashSet::new(),
            log_buffer: LogBuffer::new(500),
            log_seq: 1,
            log_follow: true,
            log_rearm: false,
            log_scroll: ScrollHandle::new(),
            config_scroll: ScrollHandle::new(),
            create_scroll: ScrollHandle::new(),
            metrics: None,
            storage: None,
            log_slug: None,
            create_memory_mb: default_memory_mb,
            create_draft: ConfigDraft {
                memory_mb: default_memory_mb,
                ..ConfigDraft::default()
            },
            delete_target: None,
            config: None,
            config_draft: None,
            config_dirty: false,
            pick_pack: false,
            backups: None,
            backup_restore: None,
            backup_delete: None,
            files_slug: None,
            files_path: String::new(),
            dir: None,
            files_home: HashMap::new(),
            files_home_loaded: false,
            files_home_loading: false,
            file_text: None,
            file_rename: None,
            file_delete: None,
            file_menu: None,
            pick_file: false,
            pick_mod: false,
            installed_mods: Vec::new(),
            mod_results: Vec::new(),
            mod_total: 0,
            mod_loading: false,
            mod_error: None,
            mod_source: "horizon".into(),
            mod_kind: "mod".into(),
            mod_offset: 0,
            mod_generation: 0,
            mod_details: None,
            mod_loaded_slug: None,
            loaded,
            last_refresh: None,
            server_sort: ServerSort::Name,
            selected_server: None,
            confirm_discard: false,
            toast_serial: 0,
        }
    }

    pub fn tap_background(&mut self, cx: &mut Context<Self>) {
        if let Some(field) = crate::components::input::take_tapped() {
            self.fields.focus(field);
        } else if self.fields.focused.is_some() {
            self.fields.blur();
            cx.notify();
        }
    }

    pub fn notify_toast(&mut self, text: impl Into<String>, kind: ToastKind) {
        self.toast = Some(Toast::new(text, kind));
        self.toast_serial = self.toast_serial.wrapping_add(1);
    }

    pub fn toast(&mut self, text: impl Into<String>, kind: ToastKind, cx: &mut Context<Self>) {
        self.notify_toast(text, kind);
        cx.notify();
    }

    pub fn set_error(
        &mut self,
        error: impl Into<String>,
        _window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let error = error.into();
        self.last_error = Some(error.clone());
        self.toast(error, ToastKind::Error, cx);
    }

    pub fn run_action(
        &mut self,
        method: &'static str,
        args: serde_json::Value,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let feedback = if matches!(
            method,
            "deleteServer" | "deleteBackup" | "deletePath" | "removeMod" | "cancelSetup"
        ) {
            gpui_mobile::packages::vibration::HapticFeedback::Error
        } else if matches!(method, "start" | "stop" | "restart") {
            gpui_mobile::packages::vibration::HapticFeedback::Light
        } else {
            gpui_mobile::packages::vibration::HapticFeedback::Selection
        };
        let _ = gpui_mobile::packages::vibration::haptic_feedback(feedback);
        self.busy.insert(method);
        cx.notify();
        let backend = self.backend.clone();
        let task = cx
            .background_executor()
            .spawn(async move { backend.call(method, args) });
        cx.spawn_in(window, async move |this, cx| {
            let result = task.await;
            this.update_in(cx, |this, window, cx| {
                this.busy.remove(method);
                match result {
                    Ok(_) => {
                        this.refresh_now(window, cx);
                        if matches!(method, "installMod" | "removeMod" | "importMod") {
                            this.mod_loaded_slug = None;
                            this.mod_loading = false;
                            this.mod_details = None;
                            this.load_mods(window, cx);
                        }
                        if method == "installMod" {
                            this.toast(
                                "Installed. Restart a running server to load it.",
                                ToastKind::Done,
                                cx,
                            );
                        } else if method == "removeMod" {
                            this.toast("Mod removed", ToastKind::Done, cx);
                        }
                    }
                    Err(error) => this.set_error(error, window, cx),
                }
            })
            .ok();
        })
        .detach();
    }

    pub fn refresh_now(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.poll_tick = 0;
        self.spawn_refresh(window, cx);
    }

    fn poll_plan(&self) -> Vec<RefreshJob> {
        let tick = self.poll_tick;
        match self.nav.current() {
            Route::Servers if tick.is_multiple_of(LIST_POLL_TICKS) => vec![RefreshJob::App],
            Route::FilesRoot if tick.is_multiple_of(LIST_POLL_TICKS) => vec![RefreshJob::App],
            Route::Settings if tick.is_multiple_of(LIST_POLL_TICKS) => vec![RefreshJob::App],
            Route::Server {
                slug,
                tab: ServerTab::Console,
            } => vec![
                RefreshJob::Server(slug.clone()),
                RefreshJob::Logs(slug.clone(), self.log_seq),
            ],
            Route::Server {
                slug,
                tab: ServerTab::Metrics,
            } if tick.is_multiple_of(SERVER_POLL_TICKS) => vec![
                RefreshJob::Server(slug.clone()),
                RefreshJob::Metrics(slug.clone()),
                RefreshJob::Storage(slug.clone()),
            ],
            Route::Config { slug, .. } if tick.is_multiple_of(SERVER_POLL_TICKS) => vec![
                RefreshJob::Server(slug.clone()),
                RefreshJob::Config(slug.clone()),
            ],
            Route::Server {
                slug,
                tab: ServerTab::Backups,
            } if tick.is_multiple_of(SERVER_POLL_TICKS) => vec![
                RefreshJob::Server(slug.clone()),
                RefreshJob::Backups(slug.clone()),
            ],
            Route::Server { slug, .. } if tick.is_multiple_of(SERVER_POLL_TICKS) => {
                vec![RefreshJob::Server(slug.clone())]
            }
            _ => Vec::new(),
        }
    }

    fn spawn_refresh(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if self.polling {
            return;
        }
        self.polling = true;
        cx.spawn_in(window, async move |this, cx| {
            loop {
                cx.background_executor().timer(TICK).await;
                if crate::BACK_REQUESTED.swap(false, std::sync::atomic::Ordering::AcqRel) {
                    this.update_in(cx, |this, _window, cx| {
                        if !this.handle_back(cx) {
                            move_task_to_back();
                        }
                        cx.notify();
                    })
                    .ok();
                }
                let Ok((jobs, backend)) =
                    this.read_with(cx, |this, _| (this.poll_plan(), this.backend.clone()))
                else {
                    break;
                };
                if jobs.is_empty() || !app_foreground() {
                    continue;
                }
                let results = cx
                    .background_executor()
                    .spawn(async move {
                        jobs.into_iter()
                            .map(|job| job.run(backend.as_ref()))
                            .collect::<Vec<_>>()
                    })
                    .await;
                this.update_in(cx, |this, window, cx| {
                    for result in results {
                        this.apply_refresh(result, window, cx);
                    }
                    cx.notify();
                })
                .ok();
            }
            this.update_in(cx, |this, _, _| this.polling = false).ok();
        })
        .detach();
    }

    fn apply_refresh(
        &mut self,
        result: Result<RefreshResult, String>,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) {
        match result {
            Ok(RefreshResult::App(app)) => {
                self.app_state = app;
                self.loaded = true;
                self.last_refresh = Some(Instant::now());
                self.last_error = None;
            }
            Ok(RefreshResult::Server(server)) => {
                self.last_refresh = Some(Instant::now());
                if self.current_slug() == Some(server.slug.as_str()) {
                    self.server = Some(server);
                }
            }
            Ok(RefreshResult::Config(snapshot)) => {
                if !self.config_dirty {
                    if let Some(slug) = self.current_slug().map(str::to_string) {
                        self.sync_config_fields(&slug, &snapshot);
                    }
                    self.config = Some(snapshot);
                }
            }
            Ok(RefreshResult::Backups(list)) => self.backups = Some(list),
            Ok(RefreshResult::Logs(batch)) => {
                self.log_buffer.merge(batch);
                self.log_seq = self.log_buffer.next_seq();
            }
            Ok(RefreshResult::Metrics(mut metrics)) => {
                metrics.samples.sort_by_key(|sample| sample.t);
                metrics.samples.dedup_by_key(|sample| sample.t);
                if metrics.samples.len() > 120 {
                    let drop = metrics.samples.len() - 120;
                    metrics.samples.drain(0..drop);
                }
                self.metrics = Some(metrics);
            }
            Ok(RefreshResult::Storage(storage)) => self.storage = Some(storage),
            Err(error) => {
                self.last_error = Some(error);
            }
        }
    }

    pub fn load_files_home(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        if self.files_home_loading || self.files_home_loaded {
            return;
        }
        self.files_home_loading = true;
        let slugs: Vec<String> = self
            .app_state
            .servers
            .iter()
            .map(|server| server.slug.clone())
            .collect();
        let backend = self.backend.clone();
        cx.spawn_in(window, async move |this, cx| {
            let listings = cx
                .background_executor()
                .spawn(async move {
                    let mut listings = HashMap::new();
                    for slug in slugs {
                        if let Ok(dir) = backend.files(&slug, "") {
                            listings.insert(slug, dir);
                        }
                    }
                    listings
                })
                .await;
            this.update_in(cx, |this, _, cx| {
                this.files_home = listings;
                this.files_home_loaded = true;
                this.files_home_loading = false;
                cx.notify();
            })
            .ok();
        })
        .detach();
    }

    pub fn load_dir(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        let path = self.files_path.clone();
        let backend = self.backend.clone();
        cx.spawn_in(window, async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { backend.files(&slug, &path) })
                .await;
            this.update_in(cx, |this, window, cx| match result {
                Ok(dir) => {
                    this.dir = Some(dir);
                    cx.notify();
                }
                Err(error) => this.set_error(error, window, cx),
            })
            .ok();
        })
        .detach();
    }

    pub fn load_file(&mut self, path: String, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        let backend = self.backend.clone();
        cx.spawn_in(window, async move |this, cx| {
            let result = cx
                .background_executor()
                .spawn(async move { backend.read_file(&slug, &path) })
                .await;
            this.update_in(cx, |this, window, cx| match result {
                Ok(file) => {
                    this.file_text = Some(file);
                    cx.notify();
                }
                Err(error) => this.set_error(error, window, cx),
            })
            .ok();
        })
        .detach();
    }

    pub fn choose_file(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        let dir = self.files_path.clone();
        let paths = cx.prompt_for_paths(gpui::PathPromptOptions {
            files: true,
            directories: false,
            multiple: false,
            prompt: None,
        });
        cx.spawn_in(window, async move |this, cx| {
            let Ok(Ok(Some(files))) = paths.await else {
                return;
            };
            let Some(path) = files.first() else {
                return;
            };
            let args = serde_json::json!({
                "slug": slug,
                "path": path.to_string_lossy(),
                "dir": dir,
            });
            this.update_in(cx, |this, window, cx| {
                this.run_action("importFile", args, window, cx);
            })
            .ok();
        })
        .detach();
    }

    pub fn load_mods(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        if self.mod_loading {
            return;
        }
        self.mod_loading = true;
        self.mod_generation = self.mod_generation.wrapping_add(1);
        let generation = self.mod_generation;
        let backend = self.backend.clone();
        let query = self.fields.text(FieldId::ModQuery).trim().to_string();
        let source = self.mod_source.clone();
        let kind = self.mod_kind.clone();
        let offset = self.mod_offset;
        cx.spawn_in(window, async move |this, cx| {
            let (installed, results) = cx
                .background_executor()
                .spawn(async move {
                    let installed = backend.installed_mods(&slug);
                    let results = if source == "modrinth" {
                        backend.search_mods(&slug, &query, &source, &kind, offset)
                    } else {
                        backend.registry_mods(&slug, &query)
                    };
                    (installed, results)
                })
                .await;
            this.update_in(cx, |this, window, cx| {
                if generation != this.mod_generation {
                    return;
                }
                this.mod_loading = false;
                match installed {
                    Ok(list) => {
                        this.installed_mods = list.mods;
                        let ids: std::collections::HashSet<_> = this
                            .installed_mods
                            .iter()
                            .map(|entry| entry.id.clone())
                            .collect();
                        if let Ok(list) = results {
                            if offset > 0 {
                                this.mod_results.extend(list.results);
                            } else {
                                this.mod_results = list.results;
                            }
                            this.mod_total = list.total;
                            horizon_core::mods::mark_installed(&mut this.mod_results, &ids);
                            this.mod_error = None;
                        } else if let Err(error) = results {
                            this.mod_error = Some(error);
                        }
                    }
                    Err(error) => this.set_error(error, window, cx),
                }
                cx.notify();
            })
            .ok();
        })
        .detach();
    }

    pub fn choose_pack(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        let paths = cx.prompt_for_paths(gpui::PathPromptOptions {
            files: true,
            directories: false,
            multiple: false,
            prompt: None,
        });
        cx.spawn_in(window, async move |this, cx| {
            let Ok(Ok(Some(files))) = paths.await else {
                return;
            };
            let Some(path) = files.first() else {
                return;
            };
            let args = serde_json::json!({
                "slug": slug,
                "path": path.to_string_lossy(),
            });
            this.update_in(cx, |this, window, cx| {
                this.run_action("importPack", args, window, cx);
            })
            .ok();
        })
        .detach();
    }

    pub fn choose_mod(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        let paths = cx.prompt_for_paths(gpui::PathPromptOptions {
            files: true,
            directories: false,
            multiple: false,
            prompt: None,
        });
        cx.spawn_in(window, async move |this, cx| {
            let Ok(Ok(Some(files))) = paths.await else {
                return;
            };
            let Some(path) = files.first() else {
                return;
            };
            let args = serde_json::json!({
                "slug": slug,
                "path": path.to_string_lossy(),
            });
            this.update_in(cx, |this, window, cx| {
                this.run_action("importMod", args, window, cx);
            })
            .ok();
        })
        .detach();
    }

    pub fn current_slug(&self) -> Option<&str> {
        match self.nav.current() {
            Route::Server { slug, .. }
            | Route::Config { slug, .. }
            | Route::Files { slug }
            | Route::Mods { slug } => Some(slug.as_str()),
            Route::Servers | Route::Settings | Route::NewServer | Route::FilesRoot => None,
        }
    }

    fn sync_config_fields(&mut self, slug: &str, snapshot: &ConfigSnapshot) {
        let draft = &snapshot.draft;
        let name = self.server_name(slug);
        self.fields.set(FieldId::ConfigName, name);
        self.fields
            .set(FieldId::ConfigWorld, draft.world_name.clone());
        self.fields.set(FieldId::ConfigSeed, draft.seed.clone());
        self.fields.set(FieldId::ConfigMotd, draft.motd.clone());
        self.fields.set(FieldId::ConfigPort, draft.port.to_string());
        self.fields
            .set(FieldId::ConfigPlayers, draft.max_players.to_string());
        self.fields
            .set(FieldId::ConfigIdle, draft.idle_stop_minutes.to_string());
        self.fields
            .set(FieldId::ConfigView, draft.view_distance.to_string());
        self.fields
            .set(FieldId::ConfigSim, draft.simulation_distance.to_string());
        self.fields.set(FieldId::PackUrl, draft.pack_url.clone());
        self.config_draft = Some(draft.clone());
        self.config_dirty = false;
    }

    pub fn server_name(&self, slug: &str) -> String {
        self.app_state
            .servers
            .iter()
            .find(|card| card.slug == slug)
            .map(|card| card.name.clone())
            .unwrap_or_else(|| slug.to_string())
    }

    pub fn go(&mut self, route: Route, cx: &mut Context<Self>) {
        self.fields.blur();
        if matches!(route, Route::NewServer) {
            let port = (25565 + self.app_state.servers.len()).to_string();
            self.fields.set(FieldId::CreateName, "My server");
            self.fields.set(FieldId::CreatePort, port.clone());
            self.fields.set(FieldId::CreateWorld, "world");
            self.fields.set(FieldId::CreateSeed, "");
            self.fields.set(FieldId::CreateMotd, "");
            self.fields.set(FieldId::CreatePlayers, "20");
            self.fields.set(FieldId::CreateIdle, "0");
            self.fields.set(FieldId::CreateView, "10");
            self.fields.set(FieldId::CreateSim, "10");
            self.fields.set(FieldId::CreatePackUrl, "");
            self.create_memory_mb = self.app_state.default_memory_mb;
            self.create_draft = ConfigDraft {
                port: port.parse().unwrap_or(25565),
                memory_mb: self.create_memory_mb,
                ..ConfigDraft::default()
            };
            self.create_scroll = ScrollHandle::new();
        }
        if matches!(route, Route::Config { .. }) {
            self.config_scroll = ScrollHandle::new();
        }
        if matches!(route, Route::Mods { .. }) {
            self.fields.set(FieldId::ModQuery, "");
            self.mod_source = "horizon".into();
            self.mod_kind = "mod".into();
            self.mod_offset = 0;
            self.mod_error = None;
        }
        self.nav.push(route);
        self.log_buffer.clear();
        self.log_seq = 1;
        self.log_follow = true;
        self.log_rearm = false;
        self.server = None;
        self.metrics = None;
        self.storage = None;
        self.config = None;
        self.config_draft = None;
        self.config_dirty = false;
        self.confirm_discard = false;
        self.backups = None;
        self.dir = None;
        self.file_menu = None;
        self.mod_loaded_slug = None;
        self.mod_details = None;
        cx.notify();
    }

    /// Switch between the two top-level tabs without growing the back stack.
    pub fn switch_main(&mut self, route: Route, cx: &mut Context<Self>) {
        self.fields.blur();
        self.nav.reset(route.clone());
        if matches!(route, Route::FilesRoot) {
            self.files_home.clear();
            self.files_home_loaded = false;
            self.files_home_loading = false;
        }
        self.log_buffer.clear();
        self.log_seq = 1;
        self.log_follow = true;
        self.log_rearm = false;
        self.server = None;
        self.metrics = None;
        self.storage = None;
        self.config = None;
        self.config_draft = None;
        self.config_dirty = false;
        self.confirm_discard = false;
        self.backups = None;
        self.dir = None;
        self.file_menu = None;
        self.mod_loaded_slug = None;
        self.mod_details = None;
        cx.notify();
    }

    pub fn switch_main_tab(&mut self, tab: crate::components::MainTab, cx: &mut Context<Self>) {
        let target = match tab {
            crate::components::MainTab::Servers => Some(Route::Servers),
            crate::components::MainTab::Files => Some(Route::FilesRoot),
            crate::components::MainTab::Settings => Some(Route::Settings),
            crate::components::MainTab::Console => None,
        };
        if let Some(target) = target {
            if self.nav.current() == &target {
                return;
            }
        }
        match tab {
            crate::components::MainTab::Servers => self.switch_main(Route::Servers, cx),
            crate::components::MainTab::Files => self.switch_main(Route::FilesRoot, cx),
            crate::components::MainTab::Settings => self.switch_main(Route::Settings, cx),
            crate::components::MainTab::Console => {
                let slug = self
                    .selected_server
                    .clone()
                    .filter(|slug| {
                        self.app_state
                            .servers
                            .iter()
                            .any(|server| &server.slug == slug)
                    })
                    .or_else(|| {
                        self.app_state
                            .servers
                            .first()
                            .map(|server| server.slug.clone())
                    });
                match slug {
                    Some(slug) => {
                        let target = Route::Server {
                            slug: slug.clone(),
                            tab: ServerTab::Console,
                        };
                        if self.nav.current() == &target {
                            return;
                        }
                        self.go(target, cx);
                    }
                    None => {
                        self.notify_toast("Create a server first", ToastKind::Info);
                        self.switch_main(Route::Servers, cx);
                    }
                }
            }
        }
    }

    fn bottom_nav(
        &mut self,
        route: &Route,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> Option<gpui::AnyElement> {
        match route {
            Route::Servers | Route::FilesRoot | Route::Settings => {
                let selected = match route {
                    Route::FilesRoot => MainTab::Files,
                    Route::Settings => MainTab::Settings,
                    _ => MainTab::Servers,
                };
                let nav_entity = cx.entity().downgrade();
                let add_entity = cx.entity().downgrade();
                Some(
                    main_nav(
                        selected,
                        move |tab, _window, cx| {
                            nav_entity
                                .update(cx, |this, cx| this.switch_main_tab(tab, cx))
                                .ok();
                        },
                        move |_window, cx| {
                            add_entity
                                .update(cx, |this, cx| this.go(Route::NewServer, cx))
                                .ok();
                        },
                    )
                    .into_any_element(),
                )
            }
            Route::Server { slug, tab } => {
                let nav_entity = cx.entity().downgrade();
                let nav_slug = slug.clone();
                let tab = *tab;
                let _ = window;
                Some(
                    server_nav(tab, move |selected, window, cx| {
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
                    })
                    .into_any_element(),
                )
            }
            _ => None,
        }
    }

    pub fn back(&mut self, cx: &mut Context<Self>) -> bool {
        self.handle_back(cx)
    }

    fn handle_back(&mut self, cx: &mut Context<Self>) -> bool {
        if self.mod_details.take().is_some() {
            cx.notify();
            return true;
        }
        if self.fields.focused.is_some() {
            self.fields.blur();
            cx.notify();
            return true;
        }
        if matches!(self.nav.current(), Route::Config { .. }) {
            if self.confirm_discard {
                self.confirm_discard = false;
                cx.notify();
                return true;
            }
            if self.config_dirty {
                self.confirm_discard = true;
                cx.notify();
                return true;
            }
        }
        if self.nav.back() == BackAction::Handled {
            if matches!(self.nav.current(), Route::FilesRoot) {
                self.files_home.clear();
                self.files_home_loaded = false;
                self.files_home_loading = false;
            }
            self.log_buffer.clear();
            self.log_seq = 1;
            self.log_follow = true;
            self.log_rearm = false;
            self.server = None;
            self.metrics = None;
            self.storage = None;
            cx.notify();
            return true;
        }
        false
    }
}

#[cfg(any(feature = "emulator", not(target_os = "android")))]
fn emulator_backend() -> Arc<dyn Backend> {
    use horizon_core::model::{ServerCard, ServerState, VersionEntry};
    let app = AppState {
        version: "0.11".into(),
        installed: true,
        selected_version: "26.3".into(),
        default_memory_mb: 2048,
        max_memory_mb: 4096,
        device_total_bytes: 64_000_000_000,
        device_free_bytes: 24_000_000_000,
        lan_address: "192.168.1.4".into(),
        any_server_running: true,
        network: "lan".into(),
        versions: vec![VersionEntry {
            id: "26.3".into(),
            label: "26.3".into(),
            download_bytes: 157_286_400,
        }],
        servers: vec![
            ServerCard {
                slug: "demo".into(),
                name: "Demo server".into(),
                state: "ONLINE".into(),
                detail: "Serving players".into(),
                motd: "A Horizon server".into(),
                players: 1,
                max_players: 20,
                port: 25565,
                rss: 734_003_200,
                memory_limit_mb: 2048,
                uptime_seconds: 3600,
                idle_seconds_left: -1,
                starting: false,
                stopping: false,
                installing: false,
            },
            ServerCard {
                slug: "creative".into(),
                name: "Creative world".into(),
                state: "PAUSED".into(),
                detail: "Nobody online; the engine is paused".into(),
                players: 0,
                max_players: 10,
                port: 25566,
                rss: 524_288_000,
                memory_limit_mb: 1536,
                uptime_seconds: 7200,
                idle_seconds_left: 240,
                ..Default::default()
            },
            ServerCard {
                slug: "attic".into(),
                name: "Old attic".into(),
                state: "OFFLINE".into(),
                detail: String::new(),
                players: 0,
                max_players: 20,
                port: 25567,
                memory_limit_mb: 1024,
                ..Default::default()
            },
            ServerCard {
                slug: "broken".into(),
                name: "Broken test".into(),
                state: "CRASHED".into(),
                detail: "The server stopped unexpectedly".into(),
                players: -1,
                max_players: 20,
                port: 25568,
                memory_limit_mb: 1024,
                ..Default::default()
            },
        ],
        ..Default::default()
    };
    let server = ServerState {
        slug: "demo".into(),
        state: "ONLINE".into(),
        detail: "Serving players".into(),
        motd: "A Horizon server".into(),
        port: 25565,
        panel_port: 8130,
        memory_limit_mb: 2048,
        idle_minutes: 0,
        idle_seconds_left: -1,
        players: 1,
        max_players: 20,
        connections: 1,
        tps: Some(20.0),
        cpu: Some(12.5),
        mspt_avg: Some(4.1),
        mspt_p95: Some(7.8),
        chunks: 289,
        rss: 734_003_200,
        uptime_seconds: 3600,
        paused: false,
    };
    let logs: Vec<String> = (1..=200)
        .map(|index| match index % 17 {
            0 => format!("!! demo warning line {index}"),
            5 => format!("[WARN] demo warning line {index}"),
            _ => format!("[INFO] demo console line {index}: server tick complete"),
        })
        .collect();
    Arc::new(
        horizon_core::fake::FakeBackend::new(app)
            .with_server(server)
            .with_logs("demo", logs),
    )
}

fn move_task_to_back() {
    #[cfg(target_os = "android")]
    {
        let _ = gpui_mobile::android::jni::with_env(|env| {
            let activity = gpui_mobile::android::jni::activity(env)?;
            env.call_method(
                &activity,
                jni::jni_str!("moveTaskToBack"),
                jni::jni_sig!("(Z)Z"),
                &[jni::objects::JValue::Bool(true)],
            )
            .map_err(|error| {
                env.exception_describe();
                env.exception_clear();
                error.to_string()
            })?;
            Ok(())
        });
    }
}

fn safe_area() -> (f32, f32, f32, f32) {
    #[cfg(target_os = "android")]
    {
        if let Some(window) =
            gpui_mobile::android::jni::platform().and_then(|platform| platform.primary_window())
        {
            let insets = window.safe_area_insets_logical();
            return (insets.top, insets.bottom, insets.left, insets.right);
        }
    }
    (0.0, 0.0, 0.0, 0.0)
}

fn app_foreground() -> bool {
    #[cfg(target_os = "android")]
    {
        gpui_mobile::android::jni::platform()
            .map(|platform| platform.is_active())
            .unwrap_or(false)
    }
    #[cfg(not(target_os = "android"))]
    {
        true
    }
}

impl Render for HorizonApp {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        if !self.focus.is_focused(window) {
            window.focus(&self.focus, cx);
        }
        let events = input::drain_pending();
        self.fields.drain(events);
        if let Some(field) = input::take_tapped() {
            if field.is_config() {
                self.config_dirty = true;
            }
            self.fields.focus(field);
        }
        if self
            .toast
            .as_ref()
            .map(|toast| toast.expired())
            .unwrap_or(false)
        {
            self.toast = None;
        }
        if !self.started {
            self.started = true;
            self.spawn_refresh(window, cx);
        }

        let route = self.nav.current().clone();
        let body = match route.clone() {
            Route::Servers => crate::screens::servers::render(self, window, cx).into_any_element(),
            Route::Settings => {
                crate::screens::settings::render(self, window, cx).into_any_element()
            }
            Route::NewServer => {
                crate::screens::new_server::render(self, window, cx).into_any_element()
            }
            Route::FilesRoot => {
                crate::screens::files_root::render(self, window, cx).into_any_element()
            }
            Route::Server { slug, tab } => {
                crate::screens::server::render(self, &slug, tab, window, cx).into_any_element()
            }
            Route::Config { slug, return_tab } => {
                crate::screens::config::render(self, &slug, return_tab, window, cx)
                    .into_any_element()
            }
            Route::Files { slug } => {
                crate::screens::files::render(self, &slug, window, cx).into_any_element()
            }
            Route::Mods { slug } => {
                crate::screens::mods::render(self, &slug, window, cx).into_any_element()
            }
        };
        let screen_key = format!("screen-{route:?}");
        let body = div()
            .flex_1()
            .min_h(px(0.0))
            .flex()
            .flex_col()
            .child(body)
            .with_animation(
                gpui::ElementId::Name(screen_key.into()),
                Animation::new(std::time::Duration::from_millis(190))
                    .with_easing(|delta| 1.0 - (1.0 - delta).powi(3)),
                |element, delta| {
                    let eased = delta.clamp(0.0, 1.0);
                    element.opacity(eased).pt(px(12.0 * (1.0 - eased)))
                },
            );
        let nav = self.bottom_nav(&route, window, cx);

        let toast = self.toast.clone();
        let toast_serial = self.toast_serial;
        let toast_element = toast.map(|toast| {
            let duration = std::time::Duration::from_millis(220);
            div()
                .id(("toast", toast_serial))
                .absolute()
                .left(px(theme::MARGIN))
                .right(px(theme::MARGIN))
                .bottom(px(84.0))
                .child(crate::components::toast_view(&toast))
                .on_click(cx.listener(|this, _, _, cx| {
                    this.toast = None;
                    cx.notify();
                }))
                .with_animation(
                    ("toast-anim", toast_serial),
                    Animation::new(duration).with_easing(|delta| 1.0 - (1.0 - delta).powi(3)),
                    |element, delta| {
                        element
                            .bottom(px(64.0 + 20.0 * delta))
                            .opacity(delta.clamp(0.0, 1.0))
                    },
                )
        });
        let (safe_top, safe_bottom, safe_left, safe_right) = safe_area();
        div()
            .id("horizon-root")
            .track_focus(&self.focus)
            .size_full()
            .pt(px(safe_top))
            .pb(px(safe_bottom))
            .pl(px(safe_left))
            .pr(px(safe_right))
            .flex()
            .flex_col()
            .relative()
            .overflow_hidden()
            .bg(theme::color(theme::BG))
            .text_color(theme::color(theme::TEXT))
            .font_family(theme::FONT)
            .child(
                gpui::canvas(
                    |_, _, _| (),
                    |bounds, _, window, _| {
                        let step = 56.0;
                        let color = theme::alpha(theme::GRID, 0.32);
                        let width = bounds.size.width.as_f32();
                        let height = bounds.size.height.as_f32();
                        let x0 = bounds.origin.x.as_f32();
                        let y0 = bounds.origin.y.as_f32();
                        let mut x = 0.0;
                        while x <= width {
                            window.paint_quad(gpui::fill(
                                gpui::bounds(
                                    gpui::point(px(x0 + x), px(y0)),
                                    gpui::size(px(1.0), px(height)),
                                ),
                                color,
                            ));
                            x += step;
                        }
                        let mut y = 0.0;
                        while y <= height {
                            window.paint_quad(gpui::fill(
                                gpui::bounds(
                                    gpui::point(px(x0), px(y0 + y)),
                                    gpui::size(px(width), px(1.0)),
                                ),
                                color,
                            ));
                            y += step;
                        }
                    },
                )
                .absolute()
                .size_full(),
            )
            .on_key_down(cx.listener(|this, event: &gpui::KeyDownEvent, window, cx| {
                if event.keystroke.key == "escape" {
                    if this.handle_back(cx) {
                        cx.stop_propagation();
                    } else {
                        move_task_to_back();
                        cx.stop_propagation();
                    }
                } else if event.keystroke.key == "enter"
                    && this.fields.focused == Some(FieldId::ConsoleCommand)
                {
                    this.send_console(window, cx);
                    cx.stop_propagation();
                }
            }))
            .when_some(self.last_error.clone(), |d, error| {
                d.child(
                    div()
                        .w_full()
                        .px(px(theme::MARGIN))
                        .py_2()
                        .flex()
                        .flex_row()
                        .items_center()
                        .gap_2()
                        .bg(theme::alpha(theme::BAD, 0.12))
                        .child(
                            div()
                                .size(px(8.0))
                                .rounded_full()
                                .bg(theme::color(theme::BAD_TEXT)),
                        )
                        .child(
                            div()
                                .flex_1()
                                .min_w(px(0.0))
                                .flex()
                                .flex_col()
                                .child(
                                    div()
                                        .text_xs()
                                        .font_weight(gpui::FontWeight::SEMIBOLD)
                                        .text_color(theme::color(theme::BAD_TEXT))
                                        .child("Connection lost. Retrying."),
                                )
                                .child(
                                    div()
                                        .text_size(px(10.0))
                                        .text_color(theme::color(theme::MUTED))
                                        .truncate()
                                        .child(error),
                                ),
                        )
                        .child(
                            crate::components::button(
                                "retry",
                                "Retry",
                                crate::components::ButtonKind::Ghost,
                            )
                            .compact()
                            .on_click(cx.listener(|this, _, window, cx| {
                                this.refresh_now(window, cx);
                            }))
                            .into_any(),
                        ),
                )
            })
            .child(body)
            .when_some(nav, |d, nav| d.child(nav))
            .when_some(toast_element, |d, toast| d.child(toast))
    }
}

impl HorizonApp {
    pub fn send_console(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        let Some(slug) = self.current_slug().map(str::to_string) else {
            return;
        };
        let command = self.fields.text(FieldId::ConsoleCommand).trim().to_string();
        if command.is_empty() {
            return;
        }
        self.fields.set(FieldId::ConsoleCommand, "");
        self.log_follow = true;
        self.log_rearm = true;
        let args = serde_json::json!({ "slug": slug, "command": command });
        self.run_action("sendCommand", args, window, cx);
    }
}
