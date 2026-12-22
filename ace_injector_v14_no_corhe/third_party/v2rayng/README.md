# third_party/v2rayng — v2rayNG runtime, copied from upstream

This directory holds the **pinned clone of [2dust/v2rayNG](https://github.com/2dust/v2rayNG)**
and the official release binaries that the Ace Injector V2Ray runtime is built from.
The runtime (VpnService, tun2socks glue, core launcher, config pipeline, link parsers)
is **copied upstream code**, not written by us. Only the thin adapter
(`com.nusantara.injector.v2ray.AceV2RayBridge`) is ours.

## Pinned source

| Item | Value |
| --- | --- |
| Repository | https://github.com/2dust/v2rayNG |
| Tag | `2.4.4` (latest official release at integration time) |
| Commit | `376aaf6685cb5d301c234ab85049436cc8c2f372` |
| Clone command | `git clone --depth 1 --branch 2.4.4 https://github.com/2dust/v2rayNG` |
| Clone contents | `V2rayNG/` (upstream source tree, unmodified except the removal of upstream's own `.git` metadata is NOT done — the clone keeps its history for provenance) |

## Binaries taken from official GitHub release assets

| File here | Official asset | SHA-256 | Notes |
| --- | --- | --- | --- |
| `libs/libv2ray-26.9.30.aar` | https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.9.30/libv2ray.aar | `cf71680b776b9ca583747ba652f816b047a655eab875d8951e6141636d88bbd6` | Original aar (all 4 ABIs + geo assets), 62,460,270 bytes |
| `libs/libv2ray-26.9.30-arm64-v8a.aar` | repack of the same official aar | `see below` | **Built from the official aar**: identical `classes.jar`/`AndroidManifest.xml`; only `jni/arm64-v8a/libgojni.so` kept (product decision: arm64-v8a only) and the large `geoip.dat`/`geosite.dat` assets dropped (APK size; `geoip-only-cn-private.dat` kept because Ace configs reference `geoip:private`). 12,260,644 bytes |
| `app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so` | https://github.com/2dust/v2rayNG/releases/download/2.4.4/v2rayNG_2.4.4_arm64-v8a.apk → `lib/arm64-v8a/libhev-socks5-tunnel.so` | `7efaea1e30027584c0b9b20415b86bad3e3fd6007f7aa8c68bd4df563afcb39c` | 356,216 bytes, extracted from the official release APK of the same tag |
| `app/src/main/jniLibs/arm64-v8a/libhevsockstun.so` | same official release APK → `lib/arm64-v8a/libhevsockstun.so` | `478351c40cc75ad00288af46c8c9b7285653f03d861d92bbfab3c22fb3f7c552` | 252,952 bytes; standalone hev binary for the (copied) root-mode path, unused unless root mode is enabled |

SHA-256 of the official release APK itself: `f3494f743e05a74f55f2a37d642a02086c952d17e7990cf229175fb8d53d5d21`
(34,502,885 bytes, `v2rayNG_2.4.4_arm64-v8a.apk`).

SHA-256 of `jni/arm64-v8a/libgojni.so` inside `libv2ray-26.9.30-arm64-v8a.aar`:
`04837d212773ac1162a963a636bf976640dfd02d78349af49e7f9f86a69d4a70`
(the official 2.4.4 APK ships a slightly newer `libgojni.so` built from AndroidLibXrayLite
master, SHA-256 `91d4f2f1e7a61ed4c84f4a89680eb158b08570e16c9a18ee2d03aba4c9107027`;
the Java bridge API of the v26.9.30 release aar was verified with `javap` to match every
method the 2.4.4 runtime code calls: `Libv2ray.initCoreEnv/checkVersionX/measureOutboundDelay/
newCoreController/reconcileBrowserDialer`, `CoreController.startLoop/stopLoop/getIsRunning/
measureDelay/queryAllOutboundTrafficStats/registerProcessFinder`, `CoreCallbackHandler`,
`ProcessFinder.findProcessByConnection`.)

MMKV, Gson, OkHttp, kotlinx-coroutines and zxing are pulled from Maven Central by Gradle
(versions pinned in `app/build.gradle`); they are upstream dependencies of v2rayNG, not
binaries copied here.

## Geo data files (geoip.dat / geosite.dat)

Ace configs and pasted configs may route with `geoip:xx` / `geosite:xx` rules; the Xray
core resolves them against `.dat` files in the app assets dir
(`/data/user/0/<pkg>/app_assets/`). The repacked arm64 aar dropped the two large geo
assets, so they are **bundled in the app APK** (`app/src/main/assets/`) and copied to
that directory on first start / app update (`AceGeoDataManager`, reusing the upstream
`SettingsManager.initAssets` copy-on-missing routine). Provenance copies also live in
`geo/` in this directory.

Source: the **pinned official libv2ray aar itself** (the release asset of
AndroidLibXrayLite v26.9.30 that this runtime already pins, SHA-256 above). Its own
`gen_assets.sh` downloads them from the official **Loyalsoldier/v2ray-rules-dat**
GitHub releases (`https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/...`)
— i.e. the bytes are the official release data, taken from the official release asset
we already SHA-256-pin. Extracted with `unzip` from
`libs/libv2ray-26.9.30.aar` (`assets/*.dat` inside the aar).

| File | SHA-256 | Size |
| --- | --- | --- |
| `geo/geoip.dat` (=`app/src/main/assets/geoip.dat`) | `3e21484fe4b72d788439e6f16a29bf7967892dd9e82f17e087608837cb260639` | 16,514,644 bytes |
| `geo/geosite.dat` (=`app/src/main/assets/geosite.dat`) | `ff2daae83265b9892a0cab7a7a6a8ac3d7ed29e34527511f795e3322c9122671` | 10,984,134 bytes |
| `geo/geoip-only-cn-private.dat` (also ships inside the repacked aar) | `d63d99bab6f28e2ce668f15bc2f025d8b80550524f46ebd9cf4dab25c117f953` | 138,054 bytes |

Licence: Loyalsoldier/v2ray-rules-dat is **GPL-3.0**
(`LICENSES/v2ray-rules-dat-GPL-3.0.txt` at repo root).

## What is copied where

See the "Runtime code copied from v2rayNG" section of the project report for the full
file table. In short: `core/`, `service/`, `handler/`, `helper/`, `root/`, `dto/`,
`enums/`, `extension/`, `fmt/`, `util/`, `contracts/` and `AppConfig.kt` are copied into
`app/src/main/java/com/v2ray/ang/` **with their original package names and copyright
headers**, plus the config template assets (`v2ray_config.json`,
`v2ray_config_with_tun.json`, `custom_routing_*`) and the notification icons.

## Licences

| Project | Licence | Text |
| --- | --- | --- |
| v2rayNG (2dust) | GPL-3.0 | `LICENSE.v2rayng` (this dir) + `LICENSES/` at repo root |
| AndroidLibXrayLite / libv2ray.aar | LGPL-3.0 | `LICENSE.AndroidLibXrayLite` + `LICENSES/` |
| v2ray-rules-dat (geoip.dat / geosite.dat data) | GPL-3.0 | repo root `LICENSES/v2ray-rules-dat-GPL-3.0.txt` |
| Xray-core (compiled into libgojni.so) | MPL-2.0 | repo root `LICENSES/Xray-core-MPL-2.0.txt` |
| hev-socks5-tunnel | MIT | repo root `LICENSES/hev-socks5-tunnel-MIT.txt` |

Full texts also live in `LICENSES/` at the repository root and are linked from the
in-app About screen ("Open source licences").

### What GPL-3.0 means for this app (one paragraph)

v2rayNG is licensed GPL-3.0-only; because Ace Injector **distributes** copied v2rayNG
code and binaries, the whole app must be distributed under GPL-3.0-compatible terms with
complete corresponding source offered to every recipient (or a written offer for it), and
no additional restrictions may be imposed beyond GPL-3.0. The LGPL-3.0 AndroidLibXrayLite
bridge, the MPL-2.0 Xray-core and the MIT hev-socks5-tunnel components remain under their
own terms (LGPL/ file-level / permissive) and are compatible with being carried inside a
GPL-3.0 distribution. The upstream copyright and licence headers of every copied file are
preserved verbatim.
