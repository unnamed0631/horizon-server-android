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

## Risks

- Block states or content-mod registry IDs that differ => wrong blocks/items or crashes.
- Native item components that differ => item stack decode errors.
- The mod list handshake is separate; identical `.hmod` files are still required.
- Only test on a **copy** of the world with a backup. The bypass does not migrate a world.

The supported path remains the matching pair in the table above. Use the patches only to test a
specific fork/version; if it works, build the server engine from that same source (Option A) for
a permanent setup.
