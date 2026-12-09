pub mod backend;
pub mod backups;
pub mod config;
pub mod fake;
pub mod files;
pub mod format;
pub mod logs;
pub mod model;
pub mod mods;
pub mod nav;
pub mod servers;
pub mod status;

#[cfg(test)]
mod tests {
    use crate::format::bytes;

    #[test]
    fn bytes_use_binary_units() {
        assert_eq!(bytes(0), "0 B");
        assert_eq!(bytes(1024), "1.0 KB");
        assert_eq!(bytes(1536), "1.5 KB");
        assert_eq!(bytes(734_003_200), "700 MB");
    }
}
