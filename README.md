# Horizon Server (Android app)

One APK that turns the phone into a small Minecraft: Java Edition 26.3 host. No Termux, no proot, no
Java, no PC. It manages **many servers**, each in its own folder, and starts one only when you tap
Start.

## What the app does

1. **First run** — open **Settings → Game files**: a version dropdown (one entry today, because the
   engine implements 26.3) and a **Download** button. Nothing downloads until it is tapped. The app then
   unpacks `engine-data.zip` (the tables only Java could generate, shipped in the APK) and runs
   `libhorizon-engine.so --install-resources`, which fetches Minecraft from Mojang (~150 MB, no sound or
   controller data) into one prepared resource folder shared by every server. The same card stays in
   Settings to re-download or repair those files.
2. **Servers** — `files/servers/<slug>/`, each with its own `server.toml`, world, logs and backups.
   The old single `files/server/` is moved to `files/servers/default/` on first launch (idempotent; the
   world stays). A new server is one `horizon-server init` (EULA, world, port) plus a `resources` symlink.
3. **Runs** — every running server is a `horizon-server run` child of one foreground service
   (notification with Stop all, wake lock), so Android keeps it alive with the screen off.
4. **Shows** — a native overview, console, live metric graphs with storage, a backup manager, a file
   browser and a mods manager. The web panel is no longer embedded in the app; the server still serves
   it on loopback if you want it in a browser.
5. **Extends** — a **Mods** browser like the desktop launcher's: search Horizon's registry and
   Modrinth for mods, modpacks, resource packs and data packs, see how well each runs here, and
   install it checked. Java mods are ported on the phone by `horizon-port-pack` (the launcher's own
   tool), so their blocks, items, recipes and loot become runnable content. The engine is built with
   `--features mods`; a resource pack (“texture pack”) can also be picked in Config and is served to
   players over the LAN.

Nothing starts on its own: not at boot, not after an update, not when Android recreates the service.

## The mod browser

The **Mods** page is the desktop launcher's browser, cut down to what a server can do. Kind tabs:
Mods, Modpacks, Resource packs, Data packs. Source tabs: **Horizon** (the registry's `index.json`:
reviewed `.hmod` mods, resource packs, modpacks, each version with its size and SHA-256),
**Modrinth** (its v2 API, for 26.3 by default), and **CurseForge** greyed out with "coming soon".
Search, sort, and **Only what runs here** (on by default) hide what this server can't load; a result
row shows its rating (Horizon), follows and downloads (Modrinth), and **Works / Partly / Checked on
install / Doesn't run**. Tap a row for the README, the GitHub source and the project page.

What installs where, all over HTTPS and all hash-checked before a byte is kept:

| Kind | Goes to | Notes |
|---|---|---|
| Horizon mod (`.hmod`) | `horizon-mods/<id>.hmod`, turned on | content mod |
| Modrinth mod (`.jar`) | `horizon-mods/<id>/` (carried over) | `horizon-port-pack check` gives the verdict first; a "doesn't run" jar installs nothing |
| Horizon modpack (`.hpack`) | the mods it lists | client overrides are skipped |
| Resource pack | `resourcepacks/pack.zip`, served to players | the URL is written into `[properties]` at start |
| Data pack | `<world>/datapacks/` | needs the world to exist (start once) |

**Installed** lists what the browser put there: remove deletes those files only (a modpack only
forgets its record), and a mod's switch writes `mod.<id>:true|false`. The console remains the truth
about what the engine loaded at its last start.

Not offered, deliberately: shader packs (a server never draws), Java modpacks (they need the desktop
launcher's full port pipeline), native mods (compiled into a game binary) and CurseForge.

## The screens

- **Servers (home)** — a card per server: state, icon and name, engine version and player limit,
  Start/Stop, plus folder, gear and more buttons. The floating bottom bar has **Home**, **Console**,
  **+**, **Files** and **Profile**. The **+** opens the **New server** screen (name, suggested port,
  memory slider). Console opens the last selected server's console, and Profile opens Settings.
  Tapping a card opens the dashboard; the folder opens that server's files and the gear opens config.
- **Settings** — theme (Horizon or OLED black), **Game files** (version, download, download again,
  repair), and version details for the app, server files, phone memory and LAN address.
- **New server** — a full screen with name, port and memory, then a single **Create server** action.
  Back returns to the list.
- **Dashboard** — four glyph tabs above the system navigation inset:
  - **Overview**: one honest state, address, TPS / engine RAM / CPU, a thin RSS-versus-budget bar,
    uptime, the idle-stop countdown, Start/Stop, Restart, Files, Mods. (Back up lives in the Backups
    tab; Metrics is its own tab.)
  - **Console**: live installer/supervisor/engine output in a monospace, selectable list that stops
    auto-scrolling when you scroll up (a “Latest” chip resumes it; sending does too), command history
    on up/down, the last commands as chips, and answers inline. Commands go through
    `horizon-server --dir <server> cmd …`.
  - **Metrics**: the full supervisor history as graphs (TPS, tick time average and P95, players,
    engine RSS, CPU) with current values and chunks/uptime above them, plus **Storage** (game files,
    world, backups, logs, the rest, and free space on the volume). One sample a second, the last ten
    minutes; the graph keeps recording while the server is paused.
  - **Backups**: every `backups/*.zip` with its local time, size and kind; **Back up now**, **Apply**
    (restore; the current world is kept) and **Delete**. Apply works both stopped and running: the CLI
    restores in place when the server is down, and restarts it on the backup when it is up.
  - **Files**: the **Files** tab lists one folder per server with its item count and age; search
    filters the folders. Tapping one walks that server folder (open a text file, import, rename,
    delete; every path is checked to stay inside the folder). Back returns to the folder list.
  - **Mods**: the browser below, plus **Installed** (remove, and turn a mod on or off through
    `horizon-mods.txt`) and **Import** for a local `.hmod`.
- **Config** (per server, reached by the gear) — the World section is also how you switch or name a
  world (a new folder is generated on the next start). Server, Performance, Content and Danger follow,
  with a sticky **Save** that validates before writing: port 1–65535 (another server must not use it,
  but a busy port does not block saving — the console shows the bind error), max players typed as a
  number (1–100), distances 2–32, memory in range. **Content** holds the texture pack: a `.zip` from
  the phone (served to players over the LAN on start) or an HTTP(S) URL, plus “required”. “Restart to
  apply” when the server is running. The form is never rebuilt on a status poll, so it cannot go
  unclickable or lose its scroll position while the server changes state.

### States

Exactly one of **Installing**, **Starting**, **Online**, **Paused**, **Stopping**, **Offline**,
**Crashed**, **Error**. Paused (nobody online, the engine paused) is green-muted, Offline grey,
Crashed/Error red with the supervisor's own reason. The foreground notification says the same thing.
The supervisor writes `.horizon/last-exit.json` when it ends, so a crash it stopped restarting shows as
Crashed rather than a vague Offline.

### Stopping, and no orphaned worlds

Stop asks the supervisor through its own API and waits (up to three minutes) for the engine to save,
instead of SIGKILLing the supervisor while it is saving. If a supervisor is killed anyway, the engine
asks the kernel to send it SIGTERM when the supervisor dies (`PR_SET_PDEATHSIG`); if the **app** process
dies, the supervisor notices it was reparented (`HORIZON_EXIT_WITH_PARENT=1`) and stops the game
cleanly. After an older crash left only an engine, Start first stops it through the engine's own
control socket, and if that endpoint is gone too, it finds the engine (and an old supervisor) by the
server folder in `/proc` and kills them. Together these make “the world is already open in another instance” and a port that
stays busy after Stop impossible for new runs.

### Pause is not stop

`pause-when-empty-seconds` (vanilla) pauses the engine; it stays up and answers instantly.
`[server] idle_stop_minutes` (0 = never, editable in Config) saves and **stops** the engine after that
many minutes with nobody online and nobody logging in. It waits out a backup or a restart, logs one line
saying why, and the app shows the countdown (“stops in 4 min”) while it is armed.

### Memory

The Config slider reads `ActivityManager.MemoryInfo`: device total, free memory, the engine's current
RSS and what would be left for Android, and a range from 512 MB to all the memory the phone can give
right now (`availMem`), in 128 MB steps (default `min(0.55 × totalMem, 2048 MB)`). Below 500 MB left the
screen warns and Save asks once, instead of clamping the choice away. It is disabled while the server
runs (changes apply on restart) and writes `[engine] memory_limit_mb`. The supervisor caps the engine child with `setrlimit(RLIMIT_AS)` and, when
the engine runs out, logs the reason and stops instead of restarting in a loop.

The engine needs roughly 900 MB just to load: on a real x86-64 run a 1 GB limit started fine, a 768 MB
one aborted at load, and a 512 MB one stopped with a clear message. The UI says so next to the slider;
a low value is a hard limit, not a decoration.

## Why the binaries are `.so` files

Android 10+ refuses to execute a file the app can write. `nativeLibraryDir` is the one place it
allows, so `horizon-server` and `horizon-engine` ship as `jniLibs/arm64-v8a/libhorizon-*.so` and are
executed from there (`Bin.java`). `horizon-server` finds its engine there because
`crates/horizon-server/src/engine.rs` also looks for `libhorizon-engine.so`.

## The app no longer uses the web panel

The Panel tab is gone, so the app no longer needs `[panel] no_login = true` (which trusts every app
that can reach loopback). New servers are created with `no_login = false`; a server left with `true`
by version 0.8 keeps it until you change it in `server.toml`. The panel itself is still available to a
browser through a link from `horizon-server panel`.

## Build

The engine, server, port tool, and resource asset are committed and shipped as-is:

- `app/src/main/jniLibs/arm64-v8a/libhorizon-server.so` — static musl build
- `app/src/main/jniLibs/arm64-v8a/libhorizon-engine.so` — the engine with `--dedicated`
- `app/src/main/jniLibs/arm64-v8a/libhorizon-port.so` — Java mod porting
- `app/src/main/assets/engine-data.zip` — resource tables used by the first install

The Android UI is built from source. Requirements: JDK 21, Android SDK 34,
NDK 27.2.12479018, Rust nightly with the `aarch64-linux-android` target, and
`cargo-ndk` 4.1.2.

```sh
cd ui
cargo ndk -t arm64-v8a --platform 26 -o ../app/src/main/jniLibs \
  build --release -p horizon-ui
rm -f ../app/src/main/jniLibs/arm64-v8a/libgpui_mobile.so
cd ..
./gradlew assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

### Signed releases

`.github/workflows/release.yml` runs on `v*` tags and on manual dispatch. It builds
the UI, signs the release APK, and publishes the APK with `SHA256SUMS.txt` to a
GitHub release. Configure these repository secrets before tagging:

- `ANDROID_KEYSTORE_BASE64` — base64 of the release JKS/P12 file
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

To build a signed APK locally, set `ANDROID_KEYSTORE_PATH`, the same password and
alias variables, then run:

```sh
./gradlew assembleRelease -PversionName=0.11.0 -PversionCode=1100
```

### Headless emulator for UI checks

The app ships arm64 only. For layout and input checks, build an x86_64 UI-only
APK with the fake backend:

```sh
cd ui
cargo ndk -t x86_64 --platform 26 -o ../app/src/main/jniLibs \
  build --profile fast --features emulator -p horizon-ui
cd ..
./gradlew -PtestAbi=x86_64 assembleDebug
```

The fake backend shows demo servers and returns empty logs, metrics, files, and
mods. It verifies rendering, routing, Back behavior, and the keyboard. It does not
verify server, engine, backup, or mod actions.

## Why the app resolves hostnames itself

A static musl binary has no `/etc/resolv.conf` on Android, so it cannot resolve
`piston-meta.mojang.com`. The app resolves the three hosts with Android's own resolver and passes
`--resolve host=ip` to the engine, whose HTTP agent (`official_install::resolve_hosts`) uses that
table instead of the system resolver. First-run failures land in the console and `logs/<slug>.log`.

## Still open

- The panel has no mods tab and no settings form yet (`crates/horizon-server/panel/`).
- Resource install needs a network and ~150 MB free; a failure leaves `installed-v2.ok` absent, so the
  next launch retries, and the Servers screen offers “Try again”.
- The Android `dataSync` foreground-service type may be time-limited on Android 15+; a long-lived
  server on those versions needs a different service type.
