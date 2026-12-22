# third_party/v2ray — SUPERSEDED, kept for licence records only

> ACE: the runtime described below was replaced by the copied v2rayNG runtime
> in `third_party/v2rayng/` (see the README there). This directory now only
> keeps the historical record and the MPL-2.0 licence text of Xray-core; the
> binaries it pinned (libxray.so, the hev AAR) are no longer referenced by the
> build and were removed to avoid keeping two implementations.

# third_party/v2ray — pinned V2Ray/Xray dependencies (historical)

Everything in this directory is an **official, unmodified binary** downloaded
from a GitHub Release, with its checksum pinned. Nothing here is built from
source and nothing was taken from v2rayNG (GPL-3.0 — see licence note at the
bottom).

## Files

| File | What it is | Used as |
| --- | --- | --- |
| `Xray-android-arm64-v8a.zip` | Official Xray-core Android arm64 release zip | archive of record |
| `Xray-android-arm64-v8a.zip.dgst` / `.sha256.txt` | Upstream-published checksums for the zip | verification |
| `extracted/xray` | The `xray` binary from the zip | copied to `app/src/main/jniLibs/arm64-v8a/libxray.so` |
| `Xray-core-MPL-2.0-LICENSE` | MPL-2.0 licence text shipped inside the zip | About-screen notices |
| `hev-socks5-tunnel.aar` | Official hev-socks5-tunnel Android AAR (binding class `hev.htproxy.TProxyService`) | Gradle dependency (`implementation files(...)`) |

## Pinning

### Xray-core
- **Version:** v26.11.9 (latest stable release at integration time)
- **Source:** https://github.com/XTLS/Xray-core/releases/tag/v26.11.9
- **Asset:** https://github.com/XTLS/Xray-core/releases/download/v26.11.9/Xray-android-arm64-v8a.zip
- **Size:** 15,621,040 bytes
- **SHA-256 (upstream `.dgst`, matches GitHub release digest and local file):**
  `edcefc25b9b3195b11e18624c8269a969d6aabc39c6298a9a5ab29de15d46f3b`
- **Binary inside the zip:** `xray`, 33,593,272 bytes, ELF aarch64 for Android 24+,
  built by NDK r28b (official release build).
- **SHA-256 of the installed `libxray.so` (same bytes as `xray` in the zip):**
  `dbfe83c136ebb58635f5ad4e21d1df077473aa6fc4bfa1b7ee193516d0af8255`
- **Licence:** MPL-2.0 (see `Xray-core-MPL-2.0-LICENSE`)
- `geoip.dat` / `geosite.dat` from the zip are intentionally NOT bundled
  (10.7 MB; the app uses no routing rules that need them).

### hev-socks5-tunnel
- **Version:** 2.20.0
- **Source:** https://github.com/heiher/hev-socks5-tunnel/releases/tag/2.20.0
- **Asset:** https://github.com/heiher/hev-socks5-tunnel/releases/download/2.20.0/hev-socks5-tunnel.aar
- **Size:** 617,551 bytes
- **SHA-256 (matches GitHub release digest and local file):**
  `ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9`
- **Licence:** MIT (copyright (c) 2022 hev)
- The AAR carries all four ABIs; `app/build.gradle` excludes everything except
  arm64-v8a so the V2Ray path is arm64-only, matching `libxray.so`.

## Upgrade procedure

1. Pick the new release on the two project pages above.
2. `curl -L -o <file> <asset-url>` into this directory.
3. `sha256sum <file>` and compare with the release page / `.dgst` file. If they
   differ, STOP — do not ship an unverifiable binary.
4. Replace `app/src/main/jniLibs/arm64-v8a/libxray.so` with the new `xray`
   binary and update this README (version, sizes, hashes).

## Why not v2rayNG's libv2ray.aar?

v2rayNG and its libv2ray Android wrapper are **GPL-3.0**. Bundling either would
make this whole app a GPL-3.0 derivative and require publishing the complete
app source. The combination used here — Xray-core (MPL-2.0, file-level
copyleft, unmodified binary) + hev-socks5-tunnel (MIT) + the app's own glue
code — has no such obligation: only the MPL-2.0/MIT notices need to be
reproduced (see the About screen).
