# ACE Injector v15 (Kotlin & Jetpack Compose)

A modern Android rewrite of **ACE Injector** using **Kotlin**, **Jetpack Compose**, **Material 3**, and **Gradle (Kotlin DSL)**. The current app version is **15.0**.

## Key Features
- **Home Tunnel Dashboard**: Hero connect card with `VpnService.prepare()` permission flow, live `TrafficStats` delta telemetry, free-tier countdown timer, server picker bottom sheet with offline caching, payload generator (Vodacom, MTN, Telkom, CellC, Universal, Gaming), and proxy/SNI dialogs.
- **10 Tunnel Methods**: SSH Direct/Websocket, WS Proxy, SSL/TLS (Stunnel), WS SSL, WS SSL Proxy, SlowDNS (DNSTT), SSH SNI, Hysteria 2 (UDP), SSH UDP (UDPGW), and V2Ray / Xray.
- **Speed Boost (Turbo Mode)**: Optional QUIC (UDP/443) block, TCP Fast Open, mobile TUN MTU 1380, larger SSH socket buffers, and a global V2Ray MUX override.
- **Encrypted V2Ray / Xray Vault**: AES-256-GCM Android Keystore storage, share-link/subscription importer (`trojan://`, `vless://`, `vmess://`, `ss://`), link exporter, locked-profile masking, plus Form & live Xray JSON editor.
- **Tools & Diagnostics**: Host Checker Pro (live DNS + HTTP/proxy probe), Live Tunnel Logs with IP/credential redaction, ASPIRE AI streaming assistant, Data Usage analytics with Compose Canvas bar charts & Monthly Wrap, Notifications Inbox, SAF JSON Config Import/Export, and Device Security Check.
- **Community & Account**: Live category-filtered community feed with voting and developer replies, Google OAuth PKCE via Custom Tabs, voucher redemption, Polar checkout & portal links, referral code, linked devices viewer, and ACE Premium perks screen.
- **Adaptive UI & Customization**: Edge-to-edge layout switching between `NavigationBar` and `NavigationRail`, Light/Dark/System & AMOLED modes, 7 accent colors, 6 bundled fonts + system font, 3 notification sounds (`.wav` live preview), Split Tunneling, DNS Presets, Scheduled Connects, Data Alerts, and App Lock / `FLAG_SECURE`.

## Configuration
Online sync, Google OAuth, community feed, notifications, and server lists use credentials read via `BuildConfig`. Override them with environment variables or a local `.env` file (never commit real keys):

- `SUPABASE_URL`
- `SUPABASE_KEY`
- `ASPIRE_AI_URL` *(optional override)*
- `POLAR_CHECKOUT_URL` *(optional override)*
- `POLAR_PORTAL_URL` *(optional override)*

Compatibility identifiers from earlier builds are preserved, including the `ace_injector_v14_prefs` SharedPreferences name and ACEI2 `::v14` key material.

## Native Tunnel Core
This repository includes the Android `VpnService` plumbing, V2Ray/Xray runtime integration, and tunnel services used by the v15 app. Native libraries are packaged for `arm64-v8a`.

## Build
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug assembleRelease
```
Requires JDK 21 and Android SDK 36. If `debug.keystore` is missing, generate a local debug keystore before assembling.
