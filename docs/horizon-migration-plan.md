# Horizon engine migration plan

**Goal:** run the Android server on the Horizon 0.11 server engine and Horizon mod API again, while keeping the newer GPUI interface, the input/slider/navigation fixes, the expanded config/create-server screens, the new mods screen, and the LAN address fix.

**Status:** source migration executed on branch `feat/horizon-engine`; the UI library was rebuilt from
source and a debug APK was built. Device-only phases (app-data backup, stock-APK smoke test, world
copy, test matrix, cutover) remain — see §14.

**Target:**

- Horizon Server **0.11.0** / last Horizon integration commit **`bd10a6f`**
- Horizon engine: `libhorizon-engine.so`
- Horizon server: `libhorizon-server.so`
- Horizon port tool: `libhorizon-port.so`
- Horizon mod format: `horizon-mods/`, `horizon-mod.toml`, `horizon-mods.txt`, `.hmod`
- Minecraft 26.3
- PC client: the matching Horizon client

**Do not target 0.12.0 or 0.12.1.** Both already use the Sunrise engine.

---

## 1. Why this shape of migration

The current app is on the Sunrise/Starling engine (`def3cb2` onward). Reverting the whole branch is not a simple merge because:

- `def3cb2` replaced the binaries, assets, config schema, status API and mod paths.
- Later commits (`5491dba`, `7a25485`, `bbb8388`) migrated mods to Sunrise and should not be kept.
- `cd93225` contains the UI/input/nav work we want, but its parent is the Sunrise commit and it also carries a compiled `libhorizon_ui.so`.

The clean approach is:

1. Start from the last Horizon commit, `bd10a6f`.
2. Cherry-pick only the independent LAN fix (`37210f6`).
3. Cherry-pick the UI work (`cd93225`) without its compiled UI library.
4. Keep `bd10a6f`'s Horizon engine, config, status and mod layers.
5. Adapt the bridge between the new UI and the old engine where their field sets differ.
6. Rebuild the UI library from source.

This preserves the UI and LAN fixes while restoring the Horizon engine and mod API.

---

## 2. Commit map

| Commit | Contents | Action |
|---|---|---|
| `bd10a6f` | Last Horizon engine integration | **Base** |
| `37210f6` | `Net.java` LAN/Wi-Fi selection | **Cherry-pick** |
| `cd93225` | GPUI input/slider/nav and new screens | **Cherry-pick source, not the `.so`** |
| `def3cb2` | Sunrise/Starling engine, binaries, assets, config, status | **Do not take** |
| `eb6a5e9` | Sunrise engine setup | **Do not take** |
| `5491dba`, `7a25485`, `bbb8388` | Sunrise mod storage/API migration | **Do not take** |
| `a743915`, `ea2d93a` | Sunrise release/stock engine | **Do not take** |

`cd93225` was written on top of `def3cb2`, but its changed files are almost entirely UI. The only known conflict to expect is `ui/src/screens/config.rs`, where `def3cb2` changed a few lines.

---

## 3. Phase 0 — freeze and back up

Before any source change:

1. Tag the current state:
   ```sh
   cd android-app
   git tag before-horizon-migration
   git status --short
   ```
2. Save the current APK and its hash:
   ```sh
   sha256sum horizon-server-0.0-fast-debug.apk
   ```
3. Back up the app's data:
   - `files/servers/*` — every server, world, config, mod, backup, `mod-browser.json`
   - `files/game/` — prepared game files
   - `files/logs/`
4. Keep the backup off the phone. Installing a differently signed/release-build APK may require uninstalling the current app, and uninstall removes app data.
5. Export at least one world and verify the archive on a PC.
6. Record every installed mod: ID, version, loader, file path.

**Acceptance:** a complete app-data backup exists and has been opened/checked on another machine.

---

## 4. Phase 1 — create the Horizon baseline

Use a separate worktree so the current branch is untouched:

```sh
git worktree add ../horizon-migration bd10a6f
cd ../horizon-migration
git switch -c feat/horizon-engine
```

Verify the baseline before changing it:

```sh
./android-app/build.sh --gpui-check
cd android-app && ./gradlew assembleDebug
```

If the baseline does not build/run, stop and fix that first. Do not stack the UI port on an unverified Horizon baseline.

### Smoke test before source work

Install the stock **Horizon-Server-0.11.0.apk** on a spare phone/emulator with a new server, install Macaw's from its browser, and join from the Horizon PC client. This proves the client/server generation is compatible before touching code. If this fails, the problem is the target version, not the migration.

---

## 5. Phase 2 — cherry-pick the LAN fix and UI fixes

### 5.1 LAN fix

```sh
git cherry-pick 37210f6
```

This changes only `app/src/main/java/dev/horizon/s9/Net.java`. Verify it compiles and that `lanAddressForPacks()` still exists in the Horizon `Net.java`.

### 5.2 UI fixes

Use `-n` so the binary and conflicts can be handled before committing:

```sh
git cherry-pick -n cd93225
```

The commit touches:

- `app/src/main/java/dev/horizon/s9/BridgeActions.java`
- `app/src/main/jniLibs/arm64-v8a/libhorizon_ui.so` ← **do not take**
- `ui/core/src/config.rs`
- `ui/src/app.rs`
- `ui/src/components/bottom_nav.rs`
- `ui/src/components/input.rs`
- `ui/src/components/memory_slider.rs`
- `ui/src/screens/config.rs`
- `ui/src/screens/files_root.rs`
- `ui/src/screens/mods.rs`
- `ui/src/screens/new_server.rs`
- `ui/src/screens/server/mod.rs`
- `ui/src/screens/servers.rs`
- `ui/src/screens/settings.rs`
- `ui/vendor/gpui-mobile/src/components/material/text_input.rs`

Restore the old UI binary from the Horizon baseline instead of the Sunrise-built one:

```sh
git restore --source=bd10a6f --staged --worktree \
  app/src/main/jniLibs/arm64-v8a/libhorizon_ui.so
```

Resolve conflicts:

- **`ui/src/screens/config.rs`** — keep the new screen; map the memory control to Horizon's `engine.memory_limit_mb` instead of the Sunrise `.horizon-ui.toml` path. Keep the text-input fix so the keyboard does not close.
- **`ui/src/screens/mods.rs`** — keep the new screen; its backend should remain the Horizon `Mods`/`Install` classes. Do not import Sunrise's `.smod`/`sunrise-mods` behavior.
- **`ui/src/app.rs`** — keep the fixed bottom navigation and new routes; replace any Sunrise labels with Horizon labels.
- **`ui/core/src/config.rs`** — keep the expanded config fields; verify `BridgeJson.config` can supply them from the Horizon `server.toml`.
- **`BridgeActions.java`** — keep the full create-config payload; ensure it is written through the Horizon `ConfigWriter`.
- **`ui/vendor/.../text_input.rs`** — keep the click-propagation fix.
- **`libhorizon_ui.so`** — rebuild, do not cherry-pick.

After resolving:

```sh
git status --short
git diff --check
```

Commit the two pieces separately:

```sh
git add app/src/main/java/dev/horizon/s9/Net.java
git commit -m "Keep LAN address preference on the Horizon base"

git add ui app/src/main/java/dev/horizon/s9/BridgeActions.java
git commit -m "Port the GPUI input, navigation and screen work onto Horizon"
```

---

## 6. Phase 3 — restore the Horizon engine layer

Start from `bd10a6f`'s versions of the engine-facing files. For each file, compare the old version, the current UI expectations, and the result.

| File | Horizon baseline behavior | Migration action |
|---|---|---|
| `Bin.java` | `libhorizon-server.so`, `libhorizon-engine.so`, `libhorizon-port.so`; resources under `.local/horizon-client/26.3`; `engine-data.zip` | Restore; keep helper APIs used by the new UI |
| `Setup.java` | First-run/prepared game files, engine-data, old config keys | Restore and adapt the download/prepare methods called by the new home card |
| `Versions.java` | Horizon version entries and game-file install | Restore; keep method names used by `Setup`/bridge |
| `ConfigWriter.java` | `[engine] memory_limit_mb`, `[server] idle_stop_minutes`, `[panel] no_login` | Restore; map the new config screen fields onto these keys |
| `ServerService.java` | `horizon-server run`; `.horizon` process names; no Sunrise limiter | Restore; remove `libsunrise_limiter` use |
| `Api.java` | `.horizon/api.json` | Restore .horizon path |
| `EngineControl.java` | `.horizon/engine.json`; Horizon process detection | Restore |
| `Status.java` | Horizon status/API schema | Restore; add fields the new UI needs, with safe defaults |
| `BridgeJson.java` | Horizon app/server/config payloads | Merge old fields with the new UI's expected fields |
| `Backups.java` | Horizon run/engine checks | Restore |
| `README.md`, `LICENSE`, notices | MIT Horizon license and notices | Restore; remove the Sunrise PolyForm license and Sunrise-specific notices |
| `app/build.gradle` | 0.11 baseline + assets | Add `engine-data.zip`; remove `server-profile-26.3.zip`; bump version |
| `.github/workflows/release.yml` | Horizon release path | Update or keep disabled for local testing |
| `build.sh` | Prebuilt/app build | Remove Sunrise engine build; build only the UI or copy pinned Horizon binaries |
| `limiter/` | Sunrise memory wrapper | Remove from the active path |
| `app/src/main/jniLibs/arm64-v8a/` | Horizon binaries | Restore three `libhorizon-*`; remove `libsunrise-*` |
| `app/src/main/assets/engine-data.zip` | Horizon engine data | Restore |
| `app/src/main/assets/server-profile-26.3.zip` | Sunrise stock profile | Remove or leave unused; do not point Horizon at it |

### Binary sources

For the first working build, copy the binaries from the 0.11.0 APK:

```sh
unzip -j Horizon-Server-0.11.0.apk \
  'lib/arm64-v8a/libhorizon-*' \
  -d app/src/main/jniLibs/arm64-v8a/

unzip -p Horizon-Server-0.11.0.apk assets/engine-data.zip \
  > app/src/main/assets/engine-data.zip
```

For a reproducible release, add a later step that builds the Horizon engine/server/port tool from a pinned Horizon commit and verifies the hashes. Do not mix a Sunrise binary with Horizon Java/config code.

### Memory budget

Horizon 0.11 does not use the Sunrise limiter wrapper. Write the chosen memory to:

```toml
[engine]
memory_limit_mb = 1024
```

and remove `libsunrise_limiter.so` from `Bin`/`ServerService`. The UI memory slider can keep its existing `memoryMb` field; only the backend destination changes.

### Control/status paths

Horizon uses:

- `.horizon/engine.json`
- `.horizon/api.json`
- `.horizon/last-exit.json`

Replace every `.sunrise` path and every `libsunrise_*` process-name check with the Horizon equivalent.

---

## 7. Phase 4 — Horizon mod API

Restore/keep the Horizon mod layer; do not use the Sunrise migration on the active path.

Horizon format:

```
horizon-mods/
horizon-mods.txt
horizon-mod.toml
data/<namespace>/horizon/block/
data/<namespace>/horizon/item/
.hmod
```

Files:

| File | Required behavior |
|---|---|
| `ModList.java` | read/write `horizon-mods.txt` with `mod.<id>:true|false` |
| `Mods.java` | install/remove/import through `horizon-mods`; Horizon registry source |
| `Install.java` | use `libhorizon-port.so`; carry into `horizon-mods/<id>/`; `.hmod` support; Horizon modpacks |
| `ModsPage.java` | Horizon import paths and toggles |
| `Catalog.java` | Horizon source support; do not label every Horizon mod unsupported |
| `Installed.java` | keep `mod-browser.json`; update paths for Horizon |
| `ui/src/screens/mods.rs` | new screen, Horizon source/support text, no `.smod`/`sunrise-mods` active behavior |

### Macaw's Trapdoors 1.1.5

Do not rely on renaming Sunrise content back. Prefer a fresh Horizon port:

1. Use the Horizon port tool (`libhorizon-port.so check <jar> <out>`).
2. Install the resulting `carry/` folder as `horizon-mods/mcwtrpdoors/`.
3. Enable `mod.mcwtrpdoors:true` in `horizon-mods.txt`.
4. Install the Horizon-format content on the PC client too.
5. Verify the server log lists the content mod before joining.

A reverse conversion (`sunrise-mod.toml` → `horizon-mod.toml`, `data/*/sunrise` → `data/*/horizon`) is only a fallback for content-only mods and must be tested on a copy.

### Existing Sunrise mods

For each installed mod:

- Content-only: try a reverse conversion on a test copy.
- Code/native: re-port from the original Java/native source with the Horizon tool; do not copy the Sunrise runtime.
- Update `mod-browser.json` IDs/paths.
- Remove duplicate installs; only one copy of each mod per side.

---

## 8. Phase 5 — bridge and UI compatibility

The new UI sends more fields than the Horizon backend may return. Keep the UI, but never fake engine state.

| UI feature | Backend check |
|---|---|
| Home download card | Horizon `Setup`/`Versions` methods actually exist and use `engine-data.zip` |
| Server card | Horizon `Status`/`Api`; `.horizon` paths |
| Config screen | every field maps to a Horizon `server.toml` key; hide unsupported fields |
| Create-server screen | `BridgeActions.createServer` writes the full Horizon config |
| Mods screen | Horizon `Mods`/`Install`; source tabs/reasons match Horizon support |
| Memory slider | `engine.memory_limit_mb`, no Sunrise limiter |
| Bottom navigation | UI-only; keep |
| Text input focus | UI-only; keep |
| LAN address | `Net.java` from `37210f6`; engine-independent |

Recommended merge strategy for `BridgeJson`/`Status`:

1. Start from the Horizon version.
2. Add new UI fields with defaults if the engine does not report them.
3. Do not deserialize a required field the old engine never sends.
4. Keep the JSON keys stable so both old and new UI screens work.

---

## 9. Phase 6 — game files, config and world migration

### Game files

The current `server-profile-26.3.zip` is a Sunrise profile. Horizon 0.11 uses `engine-data.zip` and its own prepared files under `.local/horizon-client/26.3`. Use the Horizon installer; do not point Horizon at the Sunrise profile.

### Server config

For each server, rewrite `server.toml`:

- Keep `[server]`, `[world]`, `[properties]`, `[panel]`.
- Set `[engine] path` to `libhorizon-engine.so`.
- Set `[engine] resources` to the Horizon prepared files.
- Move the memory budget from `.horizon-ui.toml` to `[engine] memory_limit_mb`.
- Restore `[server] idle_stop_minutes`.
- Remove Sunrise-only keys that Horizon's parser rejects.
- Confirm the old engine supports each config-screen field; hide unsupported ones.

### World

1. Copy the entire server folder to a test location.
2. Start the Horizon server on the copy.
3. Check the log for missing mods, registry errors, or chunk failures.
4. Test save/reload.
5. If it fails, keep the Sunrise world for reference and create a fresh Horizon world. Transfer players via `playerdata`, stats and advancements only when compatible.

The current world was created by Sunrise 0.9.1. Its block/item registry IDs may not match Horizon 0.11 even with the same Macaw's version. A fresh world is the safe default.

### App data and signatures

- The 0.11.0 APK is release-signed; a debug build is differently signed.
- Installing it may require uninstalling the current app, which deletes app data.
- Back up before uninstall. Restore only data known to be compatible with Horizon.
- For side-by-side testing, use a separate `applicationId` (for example `dev.horizon.s9.horizon`) and a separate data folder; do not overwrite the current install's data.

---

## 10. Phase 7 — build and test

Build:

```sh
./android-app/build.sh --gpui-check
cd android-app && ./gradlew assembleDebug
```

Use an **arm64 phone**; the binaries are arm64. The x86_64 emulator only builds the UI.

Test matrix:

1. Fresh install; first-run game preparation.
2. Create server; start/stop/restart/stop-all.
3. Status, TPS/CPU/RAM, console, config save.
4. Backups and restore.
5. Resource pack URL and LAN address.
6. Join from the Horizon PC client.
7. Macaw's trapdoors: place, break, save, reload, rejoin.
8. Disable/re-enable the mod; verify `horizon-mods.txt`.
9. Copy a Sunrise world; document pass/fail.
10. Remove the mod; confirm the server still starts and the world reports missing mods safely.

Acceptance criteria:

- Horizon client joins with `mcwtrpdoors` 1.1.5.
- Trapdoors place and survive a restart.
- `horizon-mods.txt` controls the mod.
- No `sunrise-mods`, `sunrise-mod.toml`, `.sunrise`, `libsunrise_*` or “Sunrise” active-path strings.
- Memory, config, backups, console and server status work.
- The APK is MIT/Horizon-licensed, not the Sunrise PolyForm build.
- The UI fixes and LAN fix still work.

---

## 11. Phase 8 — cutover and rollback

Cutover:

1. Keep the current Sunrise APK and data backup.
2. Install the Horizon build on a test phone first.
3. Create a new server and verify Macaw's.
4. Only then migrate/restore the production server.
5. Tag the final build, for example `horizon-0.11-ui`.

Rollback:

- Reinstall the Sunrise APK and restore the backup.
- Keep the old world untouched until the Horizon world passes the test.
- Never delete `sunrise-mods` or the old world as part of the migration.

---

## 12. Risks

| Risk | Mitigation |
|---|---|
| Sunrise world incompatible with Horizon registry IDs | Test on a copy; fresh world is safest |
| Horizon client/server version mismatch | Smoke-test 0.11.0 APK + Horizon client before source work |
| APK signature/downgrade loses app data | Full backup; separate package ID for side-by-side |
| New UI expects fields the old engine lacks | Merge `BridgeJson`/`Status`; default optional fields; hide unsupported controls |
| Sunrise binaries left in the APK | Remove `libsunrise-*`; verify with `unzip -l` |
| License mix-up | Restore Horizon MIT license/notices; remove Sunrise PolyForm |
| Mod data loss | Reinstall/re-port mods; don't rename blindly; back up `horizon-mods` |
| Old engine lacks newer fixes/security | Accept as a trade-off; pin 26.3 and keep the server local/LAN |

---

## 13. Suggested execution order

1. Smoke-test the stock 0.11.0 APK and Horizon client.
2. Create the `bd10a6f` worktree.
3. Cherry-pick `37210f6` and `cd93225`.
4. Rebuild the UI; discard the cherry-picked `.so`.
5. Restore the Horizon engine/config/status files.
6. Restore the Horizon mod layer.
7. Adapt the bridge and mods screen.
8. Build a debug APK; test a fresh server.
9. Test a copied Sunrise world.
10. Cut over; tag; keep the rollback APK and backup.

---

## Appendix A — files to keep from the new UI

```
ui/src/app.rs
ui/src/components/bottom_nav.rs
ui/src/components/input.rs
ui/src/components/memory_slider.rs
ui/src/screens/config.rs
ui/src/screens/files_root.rs
ui/src/screens/mods.rs
ui/src/screens/new_server.rs
ui/src/screens/server/mod.rs
ui/src/screens/servers.rs
ui/src/screens/settings.rs
ui/vendor/gpui-mobile/src/components/material/text_input.rs
ui/core/src/config.rs                  (merge with Horizon config)
app/src/main/java/.../BridgeActions.java (merge with Horizon ConfigWriter)
app/src/main/java/.../Net.java         (from 37210f6)
```

## Appendix B — files to restore from Horizon

```
app/src/main/java/dev/horizon/s9/Bin.java
app/src/main/java/dev/horizon/s9/Setup.java
app/src/main/java/dev/horizon/s9/Versions.java
app/src/main/java/dev/horizon/s9/ConfigWriter.java
app/src/main/java/dev/horizon/s9/ServerService.java
app/src/main/java/dev/horizon/s9/Api.java
app/src/main/java/dev/horizon/s9/EngineControl.java
app/src/main/java/dev/horizon/s9/Status.java
app/src/main/java/dev/horizon/s9/BridgeJson.java
app/src/main/java/dev/horizon/s9/Backups.java
app/src/main/java/dev/horizon/s9/ModList.java
app/src/main/java/dev/horizon/s9/Mods.java
app/src/main/java/dev/horizon/s9/Install.java
app/src/main/java/dev/horizon/s9/ModsPage.java
app/src/main/java/dev/horizon/s9/Catalog.java
app/src/main/java/dev/horizon/s9/Installed.java
app/src/main/assets/engine-data.zip
app/src/main/jniLibs/arm64-v8a/libhorizon-engine.so
app/src/main/jniLibs/arm64-v8a/libhorizon-server.so
app/src/main/jniLibs/arm64-v8a/libhorizon-port.so
LICENSE
README.md
```

## Appendix C — files to remove from the active Sunrise path

```
libsunrise-engine.so
libsunrise-server.so
libsunrise-port-pack.so
libsunrise_limiter.so
app/src/main/assets/server-profile-26.3.zip
limiter/
```

## Appendix D — verification commands

```sh
# No Sunrise engine artifacts left
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep -E 'libsunrise|sunrise'

# Horizon binaries present
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep libhorizon

# Java/UI compile
./android-app/build.sh --gpui-check
cd android-app && ./gradlew assembleDebug

# Server log after start
adb logcat | grep -iE 'horizon|engine|mod'
```

---

## 14. Execution record (2026-12-10)

Worktree `../horizon-migration`, branch `feat/horizon-engine`, based on `bd10a6f`.

### Commits

| Commit | Contents |
|---|---|
| `c99083b` | `37210f6` cherry-picked cleanly; only `Net.java` changed |
| `05aa8d7` | `cd93225` UI source ported; its `.so` discarded and the `bd10a6f` UI binary restored |
| `0ff4b1e` | Mods screen gets Horizon's `blocked` support verdict; `libhorizon_ui.so` rebuilt from source |
| `caf6941` | One-time rewrite of an old `server.toml` plus the resources-symlink repair |
| `a2718bf` | UI-only `build.sh`, version 0.11.1, upgrade notes |
| `c199900` | Legacy detection by engine filename after the emulator test caught a package-name match |

### Verified

- Phase 0: tagged `before-horizon-migration` at `bbb8388`; the then-current APK hashes were
  `13287530c57868491af6cd8b02d78ea1d8dafbd4972f3fb5b96d15b166fc9dbd`
  (`horizon-server-0.0-fast-debug.apk`) and
  `5344aa9a03ab1e0920dd55b1a06de64ae2fd462a77345dbe8b5bd2c854654ca9`
  (`horizon-server-0.0-debug.apk`). App-data backup and world export remain device-only.
- Baseline `assembleDebug` on `bd10a6f`: `BUILD SUCCESSFUL`.
- `cargo ndk check -p horizon-ui`: passed (`Finished dev profile`).
- `cargo test -p horizon-core`: 39 passed, 0 failed.
- `./build.sh`: `libhorizon_ui.so` compiled from source (release; 7m52s first build, 54.93s
  incremental) and `assembleDebug` succeeded.
- APK `horizon-server-0.11.1-debug.apk`: 51,726,137 bytes,
  sha256 `30bc90e8c6a509b3fe659c28ebd31bed5b75d88bf644ca29ce6692037b83b8c7`.
- `aapt2 dump badging`: `versionCode='12' versionName='0.11.1'`, `dev.horizon.s9`.
- Native libraries in the APK: `libhorizon-engine.so`, `libhorizon-port.so`,
  `libhorizon-server.so`, `libhorizon_ui.so`. No `libsunrise-*`, no `libgpui_mobile.so`, and no
  `sunrise`/`starling` file names.
- Assets: `engine-data.zip` only; no `server-profile-26.3.zip`.
- The `libhorizon_ui.so` inside the APK hashes to the built file
  (`fe241c9ae210b2038ff17c128f2318c21e1a8886abdf22c6d329f614991ffe04`).
- `classes*.dex` contains no `sunrise`/`starling` strings.
- `LICENSE` is the 85-line MIT Horizon license; no PolyForm text.
- x86_64 emulator (UI-only build): the app launched, and the home, server and config screens
  rendered from the rebuilt library. A synthetic old `server.toml` was migrated on first launch:
  `engine.path` became `libhorizon-engine.so`, `resources` became
  `.../.local/horizon-client/26.3`, `memory_limit_mb = 1536` and `idle_stop_minutes = 5` were
  added, and the server log recorded the migration. This exercises the JNI bridge; the arm64
  engine itself was not run.

### Code adaptations beyond the cherry-picks

- `BridgeActions.createServer` writes the whole create form through Horizon `ConfigWriter`; every
  `ConfigDraft` field maps to a Horizon key (`engine.memory_limit_mb`, `server.idle_stop_minutes`,
  `panel.bind`, ...). `BridgeJson.config` already returned all of them.
- `Mods.payload` adds `blocked` from `Catalog.support(project) == Catalog.Support.NO`. The UI
  deserializes it with a default, so an older payload still parses.
- `Servers.migrate` rewrites an old server's `engine.path` and `engine.resources`, moves
  `memory_mb`/`idle_minutes` from `.horizon-ui.toml` into `server.toml`, and leaves the old file
  in place for rollback. Detection keys on the engine filename (`libhorizon-engine.so`) rather
  than the package name, so it runs once and cannot be suppressed by `dev.horizon.s9`.
- `Servers.linkResources` replaces a stale resources symlink; a real folder is never touched.

### Remaining device-only work

1. Phase 0 app-data backup and world export (§3).
2. Stock `Horizon-Server-0.11.0.apk` + Horizon PC client smoke test (§4).
3. Test matrix on an arm64 phone (§10): fresh install; create/start/stop; status, config, backups
   and console; LAN pack URL; join from the PC client; Macaw's trapdoors 1.1.5; enabling and
   disabling it through `horizon-mods.txt`; a copied Sunrise world.
4. Cutover and tag `horizon-0.11-ui` (§11), keeping the Sunrise APK and backup for rollback.

The APK is debug-signed (`CN=Android Debug`). Installing it over the release-signed Sunrise build
needs an uninstall, which deletes app data, so do the Phase 0 backup first.
