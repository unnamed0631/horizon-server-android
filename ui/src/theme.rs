use std::sync::atomic::{AtomicU8, Ordering};

use gpui::Hsla;

pub const BG: u32 = 0x0B0C0A;
pub const SURFACE: u32 = 0x141512;
pub const SURFACE_2: u32 = 0x1C1E19;
pub const INPUT: u32 = 0x0F100D;
pub const NAV_BG: u32 = 0x181A15;
pub const BORDER: u32 = 0x2A2D25;
pub const GRID: u32 = 0x252821;
pub const TEXT: u32 = 0xF2F4EE;
pub const MUTED: u32 = 0x9AA093;
pub const NAV_ICON: u32 = 0xE9ECE4;
pub const ACCENT: u32 = 0x5BE37D;
pub const ACCENT_SOFT: u32 = 0x17331F;
pub const ACCENT_DEEP: u32 = 0x123D22;
pub const OK: u32 = 0x2E7D4A;
pub const OK_TEXT: u32 = 0x5BE37D;
pub const PAUSED: u32 = 0x2E7D4A;
pub const WARN: u32 = 0xC79A3B;
pub const WARN_TEXT: u32 = 0xEBCB6B;
pub const BAD: u32 = 0xB4453C;
pub const BAD_TEXT: u32 = 0xF07B72;
pub const ON_ACCENT: u32 = 0x07130A;

pub const FONT: &str = "Geist";
pub const DISPLAY: &str = "Bricolage Grotesque Display";
pub const MONO: &str = "Geist Mono";

pub const MARGIN: f32 = 16.0;
pub const GAP: f32 = 12.0;
pub const RADIUS: f32 = 20.0;
pub const TOUCH: f32 = 48.0;

pub const THEME_HORIZON: u8 = 0;
pub const THEME_OLED: u8 = 1;

static THEME_MODE: AtomicU8 = AtomicU8::new(THEME_HORIZON);

pub fn mode() -> u8 {
    THEME_MODE.load(Ordering::Relaxed)
}

pub fn set_mode(mode: u8) {
    THEME_MODE.store(mode, Ordering::Relaxed);
}

pub fn theme_label(mode: u8) -> &'static str {
    match mode {
        THEME_OLED => "OLED",
        _ => "Horizon",
    }
}

fn themed(hex: u32) -> u32 {
    if mode() != THEME_OLED {
        return hex;
    }
    match hex {
        BG => 0x000000,
        SURFACE => 0x0A0B09,
        SURFACE_2 => 0x131410,
        INPUT => 0x000000,
        NAV_BG => 0x0D0E0B,
        BORDER => 0x24261F,
        _ => hex,
    }
}

pub fn color(hex: u32) -> Hsla {
    let hex = themed(hex);
    let r = ((hex >> 16) & 0xFF) as f32 / 255.0;
    let g = ((hex >> 8) & 0xFF) as f32 / 255.0;
    let b = (hex & 0xFF) as f32 / 255.0;
    let max = r.max(g).max(b);
    let min = r.min(g).min(b);
    let delta = max - min;
    let l = (max + min) / 2.0;
    if delta < f32::EPSILON {
        return gpui::hsla(0.0, 0.0, l, 1.0);
    }
    let s = if l <= 0.5 {
        delta / (max + min)
    } else {
        delta / (2.0 - max - min)
    };
    let h = if (max - r).abs() < f32::EPSILON {
        let mut hue = (g - b) / delta;
        if hue < 0.0 {
            hue += 6.0;
        }
        hue / 6.0
    } else if (max - g).abs() < f32::EPSILON {
        ((b - r) / delta + 2.0) / 6.0
    } else {
        ((r - g) / delta + 4.0) / 6.0
    };
    gpui::hsla(h, s, l, 1.0)
}

pub fn alpha(hex: u32, a: f32) -> Hsla {
    let mut c = color(hex);
    c.a = a;
    c
}

pub fn state_text_tone(state: &str) -> u32 {
    match state {
        "ONLINE" => OK_TEXT,
        "PAUSED" => OK_TEXT,
        "STARTING" | "INSTALLING" | "STOPPING" => WARN_TEXT,
        "CRASHED" | "ERROR" => BAD_TEXT,
        _ => MUTED,
    }
}

pub fn state_tone(state: &str) -> u32 {
    match state {
        "ONLINE" => OK,
        "PAUSED" => PAUSED,
        "STARTING" | "INSTALLING" | "STOPPING" => WARN,
        "CRASHED" | "ERROR" => BAD,
        _ => MUTED,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_state_has_a_tone() {
        for state in [
            "ONLINE",
            "OFFLINE",
            "STARTING",
            "STOPPING",
            "PAUSED",
            "INSTALLING",
            "CRASHED",
            "ERROR",
        ] {
            assert_ne!(state_tone(state), 0);
        }
        assert_eq!(state_tone("ONLINE"), OK);
        assert_eq!(state_tone("CRASHED"), BAD);
    }
}
