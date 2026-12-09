# Vendored dependencies

## gpui-mobile

- **Upstream URL:** https://github.com/itsbalamurali/gpui-mobile
- **Commit:** `5f6afdb570ac2d14f239c8b1e81e483392e9afdd`
- **Copied on:** 2026-12-04
- **Local changes:** none
- **License:** Apache-2.0 (dual/triple-licensed upstream under `GPL-3.0-or-later OR AGPL-3.0-or-later OR Apache-2.0`; chosen `Apache-2.0`)

## Local changes

- `src/android/jni.rs`: adds `set_back_fallback` and consumes the Android Back key when GPUI did not handle it. This lets the host decide between navigation and moving the task to the background without finishing the activity. It avoids a duplicate `android_main` call when the activity is recreated in the same process.
