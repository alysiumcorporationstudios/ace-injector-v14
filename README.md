# ACE Injector v15 (Kotlin & Jetpack Compose)

A modern Android rewrite of **ACE Injector v15** using **Kotlin**, **Jetpack Compose**, **Material 3**, and **Gradle (Kotlin DSL)**.

The installed app version is **15.0** (`versionName` in `app/build.gradle.kts`).

## Key Features
- **Home Tunnel Dashboard**: Hero connect card with `VpnService.prepare()` permission flow, live `TrafficStats` delta telemetry, free-tier countdown timer, server picker bottom sheet with offline caching, payload generator (Vodacom, MTN, Telkom, CellC, Universal, Gaming), and proxy/SNI dialogs.
- **10 Tunnel Methods**: SSH Direct/Websocket, WS Proxy, SSL/TLS (Stunnel), WS SSL, WS SSL Proxy, SlowDNS (DNSTT), SSH SNI, Hysteria 2 (UDP), SSH UDP (UDPGW), and V2Ray / Xray.
- **Encrypted V2Ray / Xray Vault**: AES-256-GCM Android Keystore storage, share-link/subscription importer (`trojan://`, `vless://`, `vmess://`, `ss://`), link exporter, locked-profile masking, plus Form & live Xray JSON editor.
- **Tools & Diagnostics**: Host Checker Pro (live DNS + HTTP/proxy probe), Live Tunnel Logs with IP/credential redaction, ASPIRE AI streaming assistant, Data Usage analytics with Compose Canvas bar charts & Monthly Wrap, Notifications Inbox, SAF JSON Config Import/Export, and Device Security Check.
- **Community & Account**: Live category-filtered community feed with voting and developer replies, Google OAuth PKCE via Custom Tabs, voucher redemption, Polar checkout & portal links, referral code, linked devices viewer, and ACE Premium perks screen.
- **Adaptive UI & Customization**: Edge-to-edge layout switching between `NavigationBar` and `NavigationRail`, Light/Dark/System & AMOLED modes, 7 accent colors, 6 bundled fonts + system font, 3 notification sounds (`.wav` live preview), Split Tunneling, DNS Presets, Scheduled Connects, Data Alerts, and App Lock / `FLAG_SECURE`.

## Configuration
Online sync, Google OAuth, community feed, notifications, and server lists use Supabase credentials read via `BuildConfig`. Provide these as environment variables or a local untracked `.env` file at the repository root:

- `SUPABASE_URL`
- `SUPABASE_KEY`
- `ASPIRE_AI_URL` *(optional override)*
- `POLAR_CHECKOUT_URL` *(optional override)*
- `POLAR_PORTAL_URL` *(optional override)*

If those values are unset, the Gradle build falls back to the defaults already declared in `app/build.gradle.kts`.

Gemini AI Studio scaffolding (`metadata.json`, `.env.example`) and Supabase SQL files are not part of the Android project and are excluded from the app and APK.

## Project layout
The buildable Android project is the root Gradle module (`settings.gradle.kts` + `app/`). The historical import archive `ace_injector_v14_no_corhe.zip` is source material from the earlier v14 tree and is not packaged into the APK.

Native tunnel libraries used by this v15 build live under `app/libs/` (`libv2ray-26.9.30-arm64-v8a.aar`) and `app/src/main/jniLibs/`.

## Build
```bash
./gradlew assembleDebug
./gradlew assembleRelease
```
Requires JDK 21 and Android SDK 36.

`assembleRelease` currently uses the project's existing debug signing config and a **local, untracked** `debug.keystore` (generated on first build if missing). Those APKs are for local testing. Distribute production builds only with a private release key that stays outside the repository.
