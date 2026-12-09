use crate::backend::{Backend, BackendResult};
use gpui_mobile::android::jni as platform_jni;
use horizon_core::backups::BackupList;
use horizon_core::config::ConfigSnapshot;
use horizon_core::files::{DirListing, FileText};
use horizon_core::model::*;
use horizon_core::mods::{InstalledList, ModSearch};
use jni::objects::JValue;
use serde_json::Value;

pub struct JniBackend;

impl JniBackend {
    pub fn new() -> Self {
        Self
    }
}

fn parse<T: serde::de::DeserializeOwned>(json: &str) -> Result<T, String> {
    let envelope: Envelope<T> =
        serde_json::from_str(json).map_err(|error| format!("bridge JSON: {error}"))?;
    if !envelope.ok {
        return Err(envelope.error);
    }
    envelope
        .value
        .ok_or_else(|| "bridge returned no value".into())
}

fn parse_nullable<T: serde::de::DeserializeOwned + Default>(json: &str) -> Result<T, String> {
    let envelope: Envelope<T> =
        serde_json::from_str(json).map_err(|error| format!("bridge JSON: {error}"))?;
    if !envelope.ok {
        return Err(envelope.error);
    }
    Ok(envelope.value.unwrap_or_default())
}

fn jstr<'local>(
    env: &mut jni::Env<'local>,
    value: &str,
) -> Result<jni::objects::JString<'local>, String> {
    env.new_string(value).map_err(|e| e.to_string())
}

/// Runs a bridge call with the app class loader. The body owns every Java string
/// it creates, so the arguments stay alive until `call_static_method` returns.
macro_rules! bridge {
    (|$env:ident, $class:ident| $body:block) => {
        platform_jni::with_env(|$env| {
            let $class = platform_jni::find_app_class($env, "dev.horizon.s9.Bridge")?;
            $body
        })
    };
}

macro_rules! call_static {
    ($env:ident, $class:ident, $method:literal, $sig:literal, $args:expr) => {{
        let result = $env.call_static_method(
            &$class,
            jni::jni_str!($method),
            jni::jni_sig!($sig),
            $args.as_slice(),
        );
        result.map_err(|error| {
            $env.exception_describe();
            $env.exception_clear();
            error.to_string()
        })?
    }};
}

fn string_result(
    env: &mut jni::Env<'_>,
    result: jni::objects::JValueOwned<'_>,
) -> Result<String, String> {
    let object = result.l().map_err(|error| error.to_string())?;
    Ok(platform_jni::get_string(env, &object))
}

impl Backend for JniBackend {
    fn app_state(&self) -> BackendResult<AppState> {
        let json = bridge!(|env, class| {
            let args: [JValue; 0] = [];
            let result = call_static!(env, class, "appState", "()Ljava/lang/String;", args);
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn server_state(&self, slug: &str) -> BackendResult<ServerState> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s)];
            let result = call_static!(
                env,
                class,
                "serverState",
                "(Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn config(&self, slug: &str) -> BackendResult<ConfigSnapshot> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s)];
            let result = call_static!(
                env,
                class,
                "config",
                "(Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn backups(&self, slug: &str) -> BackendResult<BackupList> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s)];
            let result = call_static!(
                env,
                class,
                "backups",
                "(Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn files(&self, slug: &str, path: &str) -> BackendResult<DirListing> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let p = jstr(env, path)?;
            let args = [JValue::Object(&s), JValue::Object(&p)];
            let result = call_static!(
                env,
                class,
                "files",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn read_file(&self, slug: &str, path: &str) -> BackendResult<FileText> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let p = jstr(env, path)?;
            let args = [JValue::Object(&s), JValue::Object(&p)];
            let result = call_static!(
                env,
                class,
                "readFile",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn installed_mods(&self, slug: &str) -> BackendResult<InstalledList> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s)];
            let result = call_static!(
                env,
                class,
                "installedMods",
                "(Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn search_mods(
        &self,
        slug: &str,
        query: &str,
        source: &str,
        kind: &str,
        offset: i32,
    ) -> BackendResult<ModSearch> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let q = jstr(env, query)?;
            let so = jstr(env, source)?;
            let k = jstr(env, kind)?;
            let args = [
                JValue::Object(&s),
                JValue::Object(&q),
                JValue::Object(&so),
                JValue::Object(&k),
                JValue::Int(offset),
            ];
            let result = call_static!(
                env,
                class,
                "searchMods",
                "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn registry_mods(&self, slug: &str, query: &str) -> BackendResult<ModSearch> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let q = jstr(env, query)?;
            let args = [JValue::Object(&s), JValue::Object(&q)];
            let result = call_static!(
                env,
                class,
                "registryMods",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn logs(&self, slug: &str, since: u64) -> BackendResult<LogBatch> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s), JValue::Long(since as i64)];
            let result = call_static!(
                env,
                class,
                "logs",
                "(Ljava/lang/String;J)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn metrics(&self, slug: &str) -> BackendResult<MetricsSnapshot> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s)];
            let result = call_static!(
                env,
                class,
                "metrics",
                "(Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn storage(&self, slug: &str) -> BackendResult<StorageSnapshot> {
        let json = bridge!(|env, class| {
            let s = jstr(env, slug)?;
            let args = [JValue::Object(&s)];
            let result = call_static!(
                env,
                class,
                "storage",
                "(Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse(&json)
    }

    fn call(&self, method: &str, args: Value) -> BackendResult<Value> {
        let args_str = args.to_string();
        let json = bridge!(|env, class| {
            let m = jstr(env, method)?;
            let a = jstr(env, &args_str)?;
            let args = [JValue::Object(&m), JValue::Object(&a)];
            let result = call_static!(
                env,
                class,
                "call",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                args
            );
            string_result(env, result)
        })?;
        parse_nullable(&json)
    }
}
