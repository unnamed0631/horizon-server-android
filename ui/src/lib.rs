pub mod app;
pub mod backend;
pub mod components;
pub mod screens;
pub mod theme;

use gpui::prelude::*;

#[cfg(target_os = "android")]
use gpui::{App, WindowOptions};

#[cfg(not(target_os = "android"))]
use gpui::{div, rgb};

#[cfg(target_os = "android")]
use gpui_mobile::android::jni;

pub static BACK_REQUESTED: std::sync::atomic::AtomicBool =
    std::sync::atomic::AtomicBool::new(false);

#[cfg(target_os = "android")]
#[no_mangle]
pub extern "system" fn Java_dev_horizon_s9_ui_HorizonActivity_nativeBack(
    _env: *mut std::ffi::c_void,
    _class: *mut std::ffi::c_void,
) {
    BACK_REQUESTED.store(true, std::sync::atomic::Ordering::Release);
}

#[cfg(target_os = "android")]
#[no_mangle]
fn android_main(app: android_activity::AndroidApp) {
    android_logger::init_once(
        android_logger::Config::default()
            .with_max_level(log::LevelFilter::Info)
            .with_tag("horizon-ui"),
    );
    jni::install_panic_hook();
    jni::set_back_fallback(|| {
        BACK_REQUESTED.store(true, std::sync::atomic::Ordering::Release);
    });
    let _platform = jni::init_platform(&app);
    let Some(shared) = jni::shared_platform() else {
        log::error!("no Android platform");
        return;
    };
    gpui::Application::with_platform(shared.into_rc()).run(|cx: &mut App| {
        install_fonts(cx);
        open_main_window(cx);
    });
}

#[cfg(target_os = "android")]
fn install_fonts(cx: &mut App) {
    let fonts = vec![
        std::borrow::Cow::Borrowed(&include_bytes!("../fonts/Geist-Regular.ttf")[..]),
        std::borrow::Cow::Borrowed(&include_bytes!("../fonts/Geist-Medium.ttf")[..]),
        std::borrow::Cow::Borrowed(&include_bytes!("../fonts/Geist-SemiBold.ttf")[..]),
        std::borrow::Cow::Borrowed(&include_bytes!("../fonts/GeistMono-Regular.ttf")[..]),
        std::borrow::Cow::Borrowed(
            &include_bytes!("../fonts/BricolageGrotesqueDisplay-SemiBold.ttf")[..],
        ),
        std::borrow::Cow::Borrowed(
            &include_bytes!("../fonts/BricolageGrotesqueHeading-SemiBold.ttf")[..],
        ),
    ];
    if let Err(error) = cx.text_system().add_fonts(fonts) {
        log::error!("failed to load fonts: {error:?}");
    }
}

#[cfg(target_os = "android")]
fn open_main_window(cx: &mut App) {
    gpui_mobile::set_system_chrome(&gpui_mobile::SystemChromeStyle {
        status_bar_color: Some(theme::BG),
        status_bar_style: gpui_mobile::StatusBarContentStyle::Light,
        navigation_bar_color: Some(theme::SURFACE),
    });
    cx.open_window(WindowOptions::default(), |_window, cx| {
        cx.new(app::HorizonApp::new)
    })
    .ok();
    cx.activate(true);
}

#[cfg(not(target_os = "android"))]
pub fn placeholder() -> impl IntoElement {
    div().size_full().bg(rgb(theme::BG))
}
