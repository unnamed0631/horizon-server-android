use std::path::{Component, Path, PathBuf};

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FileEntry {
    pub name: String,
    pub path: String,
    pub dir: bool,
    pub size_bytes: u64,
    pub modified: i64,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DirListing {
    pub path: String,
    pub parent: String,
    pub entries: Vec<FileEntry>,
    pub problem: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FileText {
    pub text: String,
    pub truncated: bool,
}

pub fn safe_join(root: &Path, relative: &str) -> Result<PathBuf, String> {
    let relative = relative.trim();
    if relative.is_empty() {
        return Ok(root.to_path_buf());
    }
    if relative.starts_with('/') {
        return Err("absolute paths are not allowed".into());
    }
    let mut out = root.to_path_buf();
    for component in Path::new(relative).components() {
        match component {
            Component::Normal(part) => out.push(part),
            Component::CurDir => {}
            _ => return Err("that path is not inside the server".into()),
        }
    }
    Ok(out)
}

pub fn parent_of(relative: &str) -> String {
    match relative.rsplit_once('/') {
        Some((parent, _)) if !parent.is_empty() => parent.to_string(),
        _ => String::new(),
    }
}

pub fn is_text_name(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    [
        ".txt", ".json", ".log", ".toml", ".yml", ".yaml", ".properties", ".md", ".csv",
        ".conf",
    ]
    .iter()
    .any(|ext| lower.ends_with(ext))
}

pub fn sort_entries(entries: &mut [FileEntry]) {
    entries.sort_by(|a, b| match (a.dir, b.dir) {
        (true, false) => std::cmp::Ordering::Less,
        (false, true) => std::cmp::Ordering::Greater,
        _ => a.name.to_lowercase().cmp(&b.name.to_lowercase()),
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn safe_join_stays_under_root() {
        let root = Path::new("/srv/server");
        assert_eq!(safe_join(root, "world/level.dat").unwrap(), root.join("world/level.dat"));
        assert_eq!(safe_join(root, "").unwrap(), root);
        assert!(safe_join(root, "../secret").is_err());
        assert!(safe_join(root, "/etc/passwd").is_err());
        assert!(safe_join(root, "world/../../x").is_err());
    }

    #[test]
    fn parents_use_forward_slashes() {
        assert_eq!(parent_of("world/level.dat"), "world");
        assert_eq!(parent_of("level.dat"), "");
        assert_eq!(parent_of(""), "");
    }

    #[test]
    fn text_names_are_known() {
        assert!(is_text_name("server.toml"));
        assert!(is_text_name("LATEST.LOG"));
        assert!(!is_text_name("world.dat"));
    }

    #[test]
    fn folders_sort_first() {
        let mut entries = vec![
            FileEntry {
                name: "b.txt".into(),
                ..Default::default()
            },
            FileEntry {
                name: "a".into(),
                dir: true,
                ..Default::default()
            },
        ];
        sort_entries(&mut entries);
        assert!(entries[0].dir);
    }
}
