# Running a PC client from another Horizon version

The server and client check that they built the **same ordered registries**: vanilla block
states (`facts.json`), the content mods' items/mob effects/entity types/menus
(`registries.json`), and native item components. Chunk, item and entity packets carry the
resulting numeric IDs. A mismatch is not a cosmetic version check; decoding with different IDs
shows wrong blocks/items or crashes.

That is why this app targets a **matching pair**:

| Server engine | Matching PC client |
|---|---|
| Horizon `1d63e0a` (the pinned 0.11 binaries) | a client built from `1d63e0a`, or the matching 0.11.0 client |

A nightly such as `2ebf00a` is **68 commits ahead** of `1d63e0a` and changes
`crates/horizon-client/src/game/native_hooks.rs`; it fails the check even when the `.hmod` is
identical. A fork can differ even at the same version string.

## Option A — correct: build both sides from the same source

Build the Android engine/server from the client's Horizon source and replace the pinned
binaries. Then the registries are the same by construction, with no bypass.

```sh
git clone https://github.com/horizon-rust/horizon.git
cd horizon
git checkout <the client's commit>
# build the engine for Android arm64 (the app's binary is aarch64 Linux musl):
cargo build --release --target aarch64-unknown-linux-musl \
  --no-default-features --features mods -p horizon-client
```

Copy the result to `app/src/main/jniLibs/arm64-v8a/libhorizon-engine.so`, rebuild the APK, and
check the supervisor/port binaries' `server.toml` and status API still match. This is a new
engine target, not the 0.11 migration; keep the 0.11 binaries for rollback.

## Option B — quick: make the client echo the server's hash

Apply `cross-version-client.patch` to the client source and rebuild it:

```sh
cd horizon
git apply /path/to/cross-version-client.patch
cargo build --release -p horizon-client --bin horizon-client
```

The client answers the server's challenge with the server's own hash, so the server accepts it.
The client still decodes using **its own** registries. This is the lowest-effort way to test the
fork, but it is a bypass, not translation.

## Option C — quick: make the server accept a mismatch

Apply `cross-version-server.patch` to the engine source, build the Android engine, and replace
`libhorizon-engine.so` as in Option A. The server logs a warning and continues. The client's
`content_verified` stays false, so it treats custom item components as not negotiated; vanilla
items without custom components are the safe case.

## Built matching 2ebf00a engine APK

The fork’s base is `2ebf00a`; an engine built from that exact source has the same block-state and
native-component registries as the client, so **modded blocks place normally** (no bypass):

```
horizon-server-0.11.1-2ebf00a-debug.apk
89,891,803 bytes
sha256 92051e210c701139654f76aca323bba63beb14ffc1bcd5cc2157fc3af92521d8
engine sha256 ae3d2e3e613e9e32842cbc7382d75be286aba64342a18395209ac7a90d5a8cf7
```

If the fork differs from `2ebf00a` (changed content/native hooks), this engine will not match
either; build the engine from the fork’s own source instead.

The test fork actually reports **Horizon nightly-2026-12-06** on its title/Mods screen, not
`2ebf00a`. The `2ebf00a` engine APK therefore only matches a `2ebf00a` client. A Dec 6 client
needs an engine built from its exact commit, and likely the matching Dec 6 `engine-data.zip`
(prepared tables), because the 0.11 app data is a different generation. Use
`horizon-client --launch-api` to get the client's exact commit (`Nightly 2026-12-06 · <hash>`).

If the client's Mods page lists `mcwfences 1.0.1` but the join says `Missing: mcwfences 1.0.1`,
the content mod is installed but **off**. Content mods start off; turn on the switch (or set
`mod.mcwfences:true` in `horizon-mods.txt`) and restart the client before rebuilding engines.

## Built compat APK (experimental)

A first server-side bypass build is:

```
horizon-server-0.11.1-compat-debug.apk
89,824,492 bytes
sha256 892b344b0311ea3083cbc874813a339bdce06164adcd81fc503a132902c00ed7
```

- Engine: Horizon `1d63e0a` + `cross-version-server.patch`, built with
  `--profile fast --target aarch64-unknown-linux-musl --no-default-features` on
  `192.168.1.8` (4 jobs) because the local 7.5 GB machine OOM-killed the release/LTO build.
  The remote needed `rustup target add aarch64-unknown-linux-musl` and the stable toolchain's
  `libdl.a` stub copied into the nightly musl `self-contained` directory.
- Engine sha256 `befec1d9e41e0550e3f964fffeb527fd9f42913b77e575ddf113c5f6e03427d4`
  (100,596,696 bytes, aarch64 static-pie). It contains the patch marker
  `content registry mismatch accepted (compatibility mode)` and the content-mod loader
  (`horizon-mod.toml`/`horizon-mods.txt`); the wasm code-mod `mods` feature is not built, but
  content `.hmod` mods load without it.
- The app repository's tracked 0.11 engine was restored after packaging; the normal
  `horizon-server-0.11.1-debug.apk` is rebuilt with the corrected resource-download text
  (`2070d3b5…`). All three APKs include the `Downloading game resources` text fix.
- Both APKs use the same debug certificate (`1f8185…`), so the compat APK updates over the
  0.11 debug install without an uninstall.

Install the compat APK, start the existing server, then join with the fork. The server logs the
compatibility warning when it accepts the mismatched client. This is the bypass in Option C; it
does not make the registries match. Test on a copied world/backup.

## Risks

- Block states or content-mod registry IDs that differ => wrong blocks/items or crashes.
- Native item components that differ => item stack decode errors.
- The mod list handshake is separate; identical `.hmod` files are still required.
- Only test on a **copy** of the world with a backup. The bypass does not migrate a world.

The supported path remains the matching pair in the table above. Use the patches only to test a
specific fork/version; if it works, build the server engine from that same source (Option A) for
a permanent setup.
