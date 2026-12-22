# ACE Injector v14 (Kotlin & Jetpack Compose)

A modern Android rewrite of **ACE Injector v14** using **Kotlin**, **Jetpack Compose**, **Material 3**, and **Gradle (Kotlin DSL)**.

## Key Features
- **Home Tunnel Dashboard**: Hero connect card with `VpnService.prepare()` permission flow, live `TrafficStats` delta telemetry, free-tier countdown timer, server picker bottom sheet with offline caching, payload generator (Vodacom, MTN, Telkom, CellC, Universal, Gaming), and proxy/SNI dialogs.
- **10 Tunnel Methods**: SSH Direct/Websocket, WS Proxy, SSL/TLS (Stunnel), WS SSL, WS SSL Proxy, SlowDNS (DNSTT), SSH SNI, Hysteria 2 (UDP), SSH UDP (UDPGW), and V2Ray / Xray.
- **Encrypted V2Ray / Xray Vault**: AES-256-GCM Android Keystore storage, share-link/subscription importer (`trojan://`, `vless://`, `vmess://`, `ss://`), link exporter, locked-profile masking, plus Form & live Xray JSON editor.
- **Tools & Diagnostics**: Host Checker Pro (live DNS + HTTP/proxy probe), Live Tunnel Logs with IP/credential redaction, ASPIRE AI streaming assistant, Data Usage analytics with Compose Canvas bar charts & Monthly Wrap, Notifications Inbox, SAF JSON Config Import/Export, and Device Security Check.
- **Community & Account**: Live category-filtered community feed with voting and developer replies, Google OAuth PKCE via Custom Tabs, voucher redemption, Polar checkout & portal links, referral code, linked devices viewer, and ACE Premium perks screen.
- **Adaptive UI & Customization**: Edge-to-edge layout switching between `NavigationBar` and `NavigationRail`, Light/Dark/System & AMOLED modes, 7 accent colors, 6 bundled fonts + system font, 3 notification sounds (`.wav` live preview), Split Tunneling, DNS Presets, Scheduled Connects, Data Alerts, and App Lock / `FLAG_SECURE`.

## Configuration (Secrets Panel)
Online sync, Google OAuth, community feed, notifications, and server lists use Supabase credentials read via `BuildConfig` (never hardcoded in source). Set these keys in the **AI Studio Secrets panel** (see `.env.example`):

- `SUPABASE_URL`
- `SUPABASE_KEY`
- `ASPIRE_AI_URL` *(optional override)*
- `POLAR_CHECKOUT_URL` *(optional override)*
- `POLAR_PORTAL_URL` *(optional override)*

## Native Tunnel Core Note (No-Core Build)
The imported repository (`ace_injector_v14_no_corhe`) does not include `libv2ray.aar` or native SSH/Hysteria2/SlowDNS execution binaries. This rewrite preserves the Android `VpnService` manifest plumbing, permission flow, session state machine, real `TrafficStats` sampling, and free-plan timer alerts inside `AceVpnService` (`app/src/main/java/com/aistudio/aceinjector/service/Services.kt`), ready for native tunnel binaries to be attached.

## Build
```bash
./gradlew assembleDebug
```
Requires JDK 21 and Android SDK 36.
