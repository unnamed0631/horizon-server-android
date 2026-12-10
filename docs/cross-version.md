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

## Built compat APK (experimental)

A first server-side bypass build is:

```
horizon-server-0.11.1-compat-debug.apk
89,978,072 bytes
sha256 be511762db66880e5a557383f0f2ba10dd558e798b360f096b1215d7477b86f4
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
  `horizon-server-0.11.1-debug.apk` is unchanged (`bab0b059…`).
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
