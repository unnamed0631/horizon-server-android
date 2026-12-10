# Horizon Server

Run Minecraft Java servers on an Android phone. No PC, Java, or root.

<img src="docs/home.png" width="320" alt="Horizon Server home screen">

[Download the latest APK](https://github.com/unnamed0631/horizon-server-android/releases/latest) · Android 8+ · arm64

## Features

- Many servers on one phone, each in its own folder.
- Start and stop on demand. Nothing starts after a reboot.
- Console, TPS/CPU/RAM graphs, backups, file browser, and config editor.
- Mod browser for Horizon and Modrinth content.
- Native GPUI interface.

## Install

1. Download the APK from [Releases](https://github.com/unnamed0631/horizon-server-android/releases/latest).
2. Open Settings and download the game files once. This needs about 150 MB and a network connection.
3. Create a server and tap Start.
4. Connect from Minecraft Java 26.3 using the address shown in the app.

The engine needs about 900 MB of RAM to load. Set the memory budget to fit your phone. Servers run in a foreground service, so Android keeps them alive with the screen off.

## Content mods and the PC client

Content mods are part of the server's block and item registry. The Horizon PC client must run
the matching 0.11 client and have the same content mods enabled; otherwise the server
disconnects with:

```
Content registry mismatch: install the same content mods as the server.
```

Install the same project and version on both sides, or copy the server's `horizon-mods/` folder
and `horizon-mods.txt` into the PC client's game folder (the one holding `options.txt`), then
restart both. The app's Mods screen lists the installed content and shows this reminder.

## Build

The engine, server, and port tool are prebuilt in `app/src/main/jniLibs/arm64-v8a`. Only the UI is compiled.

Requirements: JDK 21, Android SDK 34, NDK 27.2.12479018, Rust nightly, and cargo-ndk 4.1.2.

```sh
cd ui
cargo ndk -t arm64-v8a --platform 26 -o ../app/src/main/jniLibs \
  build --release -p horizon-ui
rm -f ../app/src/main/jniLibs/arm64-v8a/libgpui_mobile.so
cd ..
./gradlew assembleDebug
```

Or run `./build.sh`, which rebuilds `libhorizon_ui.so` only when its sources changed and then
runs `assembleDebug`; `./build.sh --gpui-check` type-checks the UI alone. The Horizon engine,
server and port tool are never rebuilt from this repository.

Releases are built and signed by `.github/workflows/release.yml` on `v*` tags.

## License

MIT. See [LICENSE](LICENSE).
