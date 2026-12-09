# Prompt: take the Horizon Android app's UI/UX to the ceiling

You are working in `/home/unnamed/CODES/rust-mc-mobile`:

- `starling/` — the Horizon fork (Rust): `horizon-server` (supervisor + web panel + control API) and
  `horizon-engine` (= `horizon-client --dedicated`, built with `--no-default-features`).
- `android-app/` — the app: framework Java only (no AndroidX, no Kotlin, no Compose), one Activity,
  `Ui.java` is the design system, `Toml.java` edits `server.toml`, `Api.java` reads the panel API,
  `ServerService.java` runs the supervisor in a foreground service, `Bin.java` execs the two binaries
  from `nativeLibraryDir` (they ship as `jniLibs/arm64-v8a/libhorizon-*.so`), `Log.java` is the
  in-memory log.
- `scripts/` — `horizon-server-files.py` (Mojang fetch), `prepare-resources.sh`, `make-engine-data.py`.

Read `android-app/README.md`, `starling/docs/server.md` (§2 architecture, §6 panel),
`starling/docs/hosting.md`, and the files above before changing anything.

## Goal

An Android app that feels like a polished, purpose-built server manager (Anvil MC is the reference
for warmth and clarity, not for layout cloning): instant to read, obvious to act on, no dead ends,
no lies in the UI. Every control must map to something the server really does.

## Product requirements (all mandatory)

### 1. A server list is the home screen

- The app manages **many servers**, not one: `files/servers/<slug>/` each with its own `server.toml`,
  `worlds/`, logs, and a shared prepared-resource folder. Migrate the current single `files/server/`
  to `files/servers/default/` on first launch (idempotent, keep the world).
- Home is a list of **server cards**: name, state dot + label, MOTD or address, players, RAM,
  uptime; primary **Start/Stop** on the card; a **gear** on every card opening that server's config.
  A "+" creates a server (name, port suggestion, memory, world).
- Tapping a card opens its dashboard (tabs: Overview, Console, Worlds, Panel). Back returns to the
  list. Nothing auto-starts, ever, including after a reboot or an app update.

### 2. States must be honest

Show exactly one of: `Installing`, `Starting`, `Online`, `Paused` (nobody online, engine paused),
`Stopping`, `Offline`, `Crashed` (supervisor reports it), `Error` (with reason).

- The engine already reports `paused` in `server-status` (`starling/crates/horizon-client/src/game/dedicated.rs`,
  `paused` field; `starling/crates/horizon-server/src/cli.rs:399` prints it). Surface it: the
  supervisor's `state.sample.game.paused` is already in `GET /api/v1/status`.
- **Never** render `Paused` as `Offline`. Paused is green-muted, Offline is grey, Crashed is red.

### 3. Idle stop, adjustable

- New `[server] idle_stop_minutes = 0` (0 = never) in `server.toml`, editable in the app.
- Supervisor behaviour: while the engine is running with zero players for that many minutes, stop
  the engine cleanly (`save-all flush`, then stop), set phase `Offline`, and log one line saying
  why. It must not fire while a player is connecting, during a backup, or during a restart.
- The UI shows the countdown ("stops in 4 min") when it is armed and players are away, and the
  config row explains the difference to vanilla's `pause-when-empty-seconds` (pause ≠ stop).
- Tests: supervisor unit test with a fake sampler (see existing tests in `supervisor.rs`).

### 4. Memory: a real slider

- The config screen has a **memory slider** that reads the device's real memory
  (`ActivityManager.MemoryInfo.totalMem` / `availMem`) and shows: allocation, device total,
  currently used by the engine, and what is left for Android.
- Range: 512 MB to `availMem - 512 MB` (headroom for the OS), defaulting to
  `min(0.55 × totalMem, 2048 MB)`, stepping in 128 MB. The slider must be disabled with an
  explanation when the server is running (changes apply on restart).
- It writes `[engine] memory_limit_mb` (new). The supervisor enforces it on the engine child with
  `setrlimit(RLIMIT_AS)` via `pre_exec` in `starling/crates/horizon-server/src/process.rs`, and
  reports in the log when the limit kills the engine. **Verify with a real run** that mimalloc's
  arenas do not make a 1 GB limit fail at startup; if they do, switch the mechanism to a cgroup
  when available, else drop the enforcement and label the value "budget" in the UI — a slider that
  lies is worse than no slider.
- Server card and overview show engine RSS against the allocation as a thin bar.

### 5. Config lives behind the gear, per server

No global config tab. Each server's config is a full screen with sections: World (name, seed, mode,
difficulty, hardcore), Server (MOTD, port, max players, online mode, whitelist, idle stop),
Performance (view distance, simulation distance, low memory, memory slider), and a sticky
**Save** that validates before writing (`port` 1–65535, `max_players` 1–100, distances 2–32,
memory ≥ 512 and ≤ device headroom) and says "restart to apply" when it matters.

### 6. Console that behaves

Live output (installer, supervisor, engine, command results), monospace, selectable, auto-scroll
that pauses when the user scrolls up and resumes with a tap. Input row with Send, history (up/down),
and the last commands as chips. Commands run through `horizon-server --dir <server> cmd …` and
their answer appears inline.

### 7. Design system

- Tokens in `Ui.java`: background `#0E1015`, surface `#171B22`, surface-2 `#1F242E`, border
  `#2A3140`, text `#E8ECF2`, muted `#94A0B2`, accent `#4C8DFF`, ok `#3DDC84`, warn `#FFC857`,
  bad `#FF5C5C`.
- Type scale: 26/20/16/15/13/12/11 sp; section labels 11 sp, letterSpacing 0.12, uppercase.
- 16 dp screen margins, 18 dp card radius, 12 dp card gaps, 48 dp minimum touch targets, one accent
  action per screen. Bottom navigation with 4 glyph + label items; the tab bar must sit above the
  system navigation inset (`WindowInsets`), and content must scroll under the status bar with the
  correct inset padding.
- Empty, loading and error states for every list. No spinners without a label. Errors show the
  server's own message, never "something went wrong".
- Motion: 150–200 ms fades/slides for tab changes and card expansion; no bouncy animations.
- Accessibility: content descriptions on icon buttons, contrast ≥ 4.5:1, talkback-order header
  first, `Switch` rows fully announced.

## Engineering constraints

- Framework Java only (no AndroidX/Kotlin/Compose), `minSdk 26`, `targetSdk 34`, arm64 only.
- Keep the binary-as-`lib*.so` trick and `nativeLibraryDir` exec; keep `[panel] no_login` for
  loopback and never combine it with a LAN bind.
- Every Rust change keeps existing tests green and adds the tests above; `cargo fmt` and clippy
  clean.
- Build commands (they work in this sandbox):
  - Rust aarch64: `RUSTUP_HOME=$PWD/.rustup-home RUSTUP_TOOLCHAIN=1.95.0-x86_64-unknown-linux-gnu
    CARGO_HOME=$PWD/.cargo-home` + musl target with `CARGO_TARGET_AARCH64_UNKNOWN_LINUX_MUSL_LINKER=$PWD/.rustup-home/toolchains/1.95.0-x86_64-unknown-linux-gnu/lib/rustlib/x86_64-unknown-linux-gnu/bin/rust-lld`,
    `CARGO_TARGET_AARCH64_UNKNOWN_LINUX_MUSL_RUSTFLAGS="-C linker-flavor=ld.lld"`,
    `CC_aarch64_unknown_linux_musl=$PWD/zig-aarch64-musl.sh`, then
    `cargo build --release --target aarch64-unknown-linux-musl --no-default-features -p horizon-server`
    and `-p horizon-client`.
  - APK: `ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_HOME=$PWD/.home JAVA_HOME=$PWD/.jdk21/jdk-21.0.5+11
    GRADLE_USER_HOME=$PWD/.gradle-home .dl/gradle-8.9/bin/gradle -p android-app --no-daemon clean assembleDebug`;
    copy the binaries into `jniLibs/arm64-v8a/` first; bump `versionCode`/`versionName` and the
    install marker when the installer changes.
- Deliver a signed debug APK at `android-app/horizon-server-<version>-debug.apk`, update
  `android-app/README.md`, and present it.

## Acceptance criteria

1. Cold start → server list, no auto-start, no spinner stuck > 300 ms without a label.
2. Create a server → it appears, its gear opens config, Save validates and persists, a restart
   applies it.
3. Start → Starting → Online with real TPS/RAM/CPU within 5 s of the panel answering; joining a
   player flips nothing green that is not true; emptying the server shows **Paused** after the
   vanilla pause window, never Offline; after `idle_stop_minutes` it stops and says why.
4. Memory slider reads the phone's real total/available memory, persists, is enforced (or is
   honestly labelled), and never allows a value that starves Android.
5. Console: type `list`, see the answer; scroll up during heavy log, auto-scroll pauses; send again
   resumes.
6. Rotation, process death and re-entry keep the list, the selected server and the log; the
   foreground service survives screen-off and shows Paused/Online truthfully in its notification.
7. No frame drops while logging 50 lines/s on an S9-class device; the list scrolls smoothly with 10
   servers.
