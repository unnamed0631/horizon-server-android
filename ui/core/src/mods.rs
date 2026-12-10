use serde::{Deserialize, Serialize};
use std::collections::HashSet;

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InstalledMod {
    pub id: String,
    pub name: String,
    pub version: String,
    pub kind: String,
    pub source: String,
    pub file_name: String,
    pub path: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InstalledList {
    pub mods: Vec<InstalledMod>,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ModResult {
    pub id: String,
    pub slug: String,
    pub name: String,
    pub summary: String,
    pub author: String,
    pub downloads: u64,
    pub kind: String,
    pub source: String,
    pub version: String,
    pub installed: bool,
    /// The backend's own support verdict; old payloads may omit it.
    #[serde(default)]
    pub blocked: bool,
    pub reason: String,
    pub page: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ModSearch {
    pub total: u64,
    pub results: Vec<ModResult>,
}

pub fn installed_ids(mods: &[InstalledMod]) -> HashSet<String> {
    mods.iter().map(|entry| entry.id.clone()).collect()
}

pub fn mark_installed(results: &mut [ModResult], installed: &HashSet<String>) {
    for result in results {
        result.installed = installed.contains(&result.id);
    }
}

pub fn filter_local(results: &[ModResult], query: &str) -> Vec<ModResult> {
    let needle = query.trim().to_lowercase();
    if needle.is_empty() {
        return results.to_vec();
    }
    results
        .iter()
        .filter(|result| {
            result.name.to_lowercase().contains(&needle)
                || result.slug.to_lowercase().contains(&needle)
                || result.summary.to_lowercase().contains(&needle)
        })
        .cloned()
        .collect()
}

pub fn kind_label(kind: &str) -> &'static str {
    match kind {
        "modpack" => "Modpack",
        "resource_pack" | "resourcepack" => "Resource pack",
        "data_pack" | "datapack" => "Data pack",
        _ => "Mod",
    }
}

pub fn compact_number(value: u64) -> String {
    if value >= 1_000_000 {
        format!("{:.1}M", value as f64 / 1_000_000.0)
    } else if value >= 1_000 {
        format!("{:.1}k", value as f64 / 1_000.0)
    } else {
        value.to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn result(name: &str, slug: &str, summary: &str) -> ModResult {
        ModResult {
            id: slug.into(),
            slug: slug.into(),
            name: name.into(),
            summary: summary.into(),
            ..Default::default()
        }
    }

    #[test]
    fn filtering_ignores_case_and_checks_summary() {
        let results = vec![
            result("Fabric API", "fabric-api", "Core hooks"),
            result("Sodium", "sodium", "Renderer"),
        ];
        assert_eq!(filter_local(&results, "").len(), 2);
        assert_eq!(filter_local(&results, "FABRIC").len(), 1);
        assert_eq!(filter_local(&results, "renderer").len(), 1);
    }

    #[test]
    fn installed_ids_mark_results() {
        let mods = vec![InstalledMod {
            id: "fabric-api".into(),
            ..Default::default()
        }];
        let ids = installed_ids(&mods);
        let mut results = vec![result("Fabric API", "fabric-api", "")];
        mark_installed(&mut results, &ids);
        assert!(results[0].installed);
    }

    #[test]
    fn blocked_flag_is_optional_and_parses() {
        let base = r#"{"id":"x","slug":"x","name":"X","summary":"","author":"",
            "downloads":0,"kind":"mod","source":"horizon","version":"",
            "installed":false,"reason":"","page":""}"#;
        let old: ModResult = serde_json::from_str(base).unwrap();
        assert!(!old.blocked);
        let new: ModResult =
            serde_json::from_str(&base.replace("}", ",\"blocked\":true}")).unwrap();
        assert!(new.blocked);
    }

    #[test]
    fn labels_and_numbers_are_compact() {
        assert_eq!(kind_label("data_pack"), "Data pack");
        assert_eq!(compact_number(999), "999");
        assert_eq!(compact_number(1200), "1.2k");
        assert_eq!(compact_number(3_400_000), "3.4M");
    }
}
