pub fn bytes(value: u64) -> String {
    const UNITS: [&str; 5] = ["B", "KB", "MB", "GB", "TB"];
    if value == 0 {
        return "0 B".into();
    }
    let mut size = value as f64;
    let mut unit = 0;
    while size >= 1024.0 && unit + 1 < UNITS.len() {
        size /= 1024.0;
        unit += 1;
    }
    if unit == 0 || size >= 100.0 {
        format!("{size:.0} {}", UNITS[unit])
    } else {
        format!("{size:.1} {}", UNITS[unit])
    }
}

/// A short label for a file timestamp in milliseconds since the epoch.
pub fn relative_time(millis: i64) -> String {
    if millis <= 0 {
        return String::new();
    }
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|duration| duration.as_millis() as i64)
        .unwrap_or(0);
    let seconds = ((now - millis) / 1000).max(0);
    match seconds {
        0..=59 => "just now".into(),
        60..=3_599 => format!("{} min. ago", seconds / 60),
        3_600..=86_399 => format!("{} hr. ago", seconds / 3_600),
        _ => format!("{} d ago", seconds / 86_400),
    }
}
