use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BackupList {
    pub entries: Vec<BackupEntry>,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BackupEntry {
    pub name: String,
    pub title: String,
    pub kind: String,
    pub size_bytes: u64,
    pub modified: i64,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_the_backup_fixture() {
        let list: BackupList = serde_json::from_str(
            r#"{
                "entries": [{
                    "name": "backup-2026-12-04-120000.zip",
                    "title": "Dec 4, 12:00",
                    "kind": "manual backup",
                    "sizeBytes": 123,
                    "modified": 1760000000000
                }]
            }"#,
        )
        .unwrap();
        assert_eq!(list.entries.len(), 1);
        assert_eq!(list.entries[0].kind, "manual backup");
        assert_eq!(list.entries[0].size_bytes, 123);
    }
}
