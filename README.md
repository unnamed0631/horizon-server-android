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

`mcwfences`, `mcwtrpdoors` and the other Macaw's mods are **content mods** (`.hmod`), not native
mods (`.hnmod`). Installing the native-mod version does not satisfy this check. Install the
content `.hmod` on both sides, or copy the server's `horizon-mods/` folder and `horizon-mods.txt`
into the PC client's game folder (the one holding `options.txt`), put the `.hmod` in
`horizon-mods/`, turn it on under Options > Mods, and restart both. The app's Mods screen lists
the installed content and shows this reminder.

### If the client still reports "mods don't match"

The check hashes the **content**, not the version string, so two builds that both call themselves
`1.0.1` still differ. Compare the files:

```sh
# on the PC, in the instance's game folder (the one with options.txt)
ls horizon-mods/mcwfences*
grep mcwfences horizon-mods.txt
sha256sum horizon-mods/mcwfences*.hmod
```

The registry's `mcwfences-1.0.1.hmod` is
`2613024a492f3a566eedd94c5218876271ded4506871e97a5f4474cf7932ee4b`. If the PC file's hash
differs, it is a local build or another copy: keep exactly one `mcwfences` content file, copy the
server's file over, and restart the client. Content mods are off by default; check that
`horizon-mods.txt` contains `mod.mcwfences:true`.

Cross-version clients are not safely supported: see [docs/cross-version.md](docs/cross-version.md)
for the registry constraint, the matching-source build, and the experimental client/server
bypass patches. For a client based on Horizon `2ebf00a`, build/install
`horizon-server-0.11.1-2ebf00a-debug.apk` (sha256 `92051e21…`); that engine matches a
`2ebf00a` client's registries, so modded blocks place normally. If the client's title/Mods
screen says `nightly-2026-12-06`, it is not `2ebf00a`: build the engine from that exact commit
and its matching `engine-data.zip` instead. The server-bypass test APK is
`horizon-server-0.11.1-compat-debug.apk` (sha256 `892b344b…`); it accepts a mismatched client
and logs a warning, so test it on a copied world. Content mods are off by default; if the Mods
page lists `mcwfences` but the join says `Missing`, enable it and restart the client first.

The engine in this APK is the Horizon **`1d63e0a`** generation. The PC client must be built
from the same commit (or the matching 0.11.0 client). A nightly client is not that: the title
screen or `horizon-client --launch-api` shows something like
`Nightly 2026-11-07 · 2ebf00a`, which is **68 commits ahead** of `1d63e0a` and changes
`native_hooks.rs`. Its prepared tables/native components differ, so it rejects the same `.hmod`
even when the file hash matches. A 0.12/Sunrise client is also incompatible.

```sh
git clone https://github.com/horizon-rust/horizon.git
cd horizon
git checkout 1d63e0a5a37a7a708eb0b32b49bf0dfeb28ed8a9
cargo build --release -p horizon-client --bin horizon-client
# run it with the same --game-dir and --resources as the server's 26.3 prepared files
```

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
