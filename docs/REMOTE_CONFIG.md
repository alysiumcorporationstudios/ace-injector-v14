# ACE Injector v16 remote config and feature flags

The v16 app is offline-first. On startup it loads compiled defaults, then the last good cache, and never waits on the network. When any internet path is available (including through the app tunnel), it refreshes `feature_flags` and `remote_config` in the background.

## Built-in remote_config defaults

These keys are compiled into the APK. If no matching row exists, current behaviour stays the same:

| Key | Default |
| --- | --- |
| `free_start_minutes` | `30` |
| `reward_minutes` | `60` |
| `fallback_claim_minutes` | `30` |
| `fallback_cooldown_hours` | `2` |
| `fallback_max_per_day` | `3` |
| `ad_network_order` | `["startio","unity"]` |
| `startio_enabled` | `true` |
| `unity_enabled` | `true` |
| `maintenance` | `{"enabled":false,"block_connect":false,"message":""}` |
| `reward_multiplier` | `1` |
| `welcome_gift_minutes` | `360` |
| `welcome_gift_enabled` | `true` |
| `gaming_free_unlimited` | `true` |
| `gaming_ad_cooldown_minutes` | `10` |
| `gaming_ad_interval_minutes` | `0` |

The app reads those seeded keys. Maintenance JSON may also include optional `title`, `ends_at`, `link_url`, and `link_label`.

## Add a flagged feature

1. Insert a `feature_flags` row whose `key` matches `[a-z0-9_]+`.
2. In Kotlin or Java, gate the UI or behaviour:

```kotlin
val enabled = RemoteConfig.isEnabled("my_feature", defaultIfMissing = false)
val payload = RemoteConfig.payload("my_feature")
if (enabled) {
    RemoteConfig.markFeatureSeen("my_feature", true)
    // show the feature
}
```

```java
boolean enabled = RemoteConfig.isEnabled("my_feature", false);
```

3. `enabled=false` is a global kill switch.
4. `allow_device_keys` forces the flag on for test devices when `enabled=true`.
5. `block_device_keys` always forces the flag off.
6. Rollout uses a stable bucket: first 4 bytes of `SHA-256(install_id + ":" + key) mod 100`. Raising `rollout_percent` from 5 to 20 keeps the original 5%.
7. Targeting uses SIM/network country (never IP), carrier name, free/premium plan, `versionCode`, and optional start/end windows.

The first time a flagged feature is shown in a session, the app sends a `feature_seen` stats event with `{flag, variant:on|off}`.

## Example flags already wired

- `walkthrough_tour` defaults **on** when no row exists. Disable the row to hide the first-run tour.
- `remote_config_demo` defaults **off**. Enable the existing DB row to show a Home demo card.
- `gaming_mode` defaults **on** when no row exists. Disable or roll it out by percent/country to hide the Home card stack.

## Cache and refresh

- Last good JSON is stored in app files and `ace_injector_v15_prefs` (storage key unchanged in v16).
- Invalid JSON is rejected and the previous cache is kept.
- Refresh happens on startup (if online), network changes, `SSH_CONECTADO`, and every 6 hours, with a 2-minute debounce.

## In-app updates

`app_versions` can include `apk_sha256`, `apk_size_bytes`, `release_notes`, `rollout_percent`, and `apk_url`.

- `download_url` is the human link shown in the update dialog (Telegram, Uptodown, or another landing page).
- `apk_url` is the direct APK file. The in-app downloader uses `apk_url` only, and falls back to `download_url` only when that link clearly points at an `.apk`.
- Settings **Auto update** defaults **on**. When it is on and a newer eligible version exists, the app downloads in the background with progress, then posts **New version has been downloaded** / **Tap to install ACE Injector vX**.
- When Auto update is off, the dialog **Update** button starts the same download with visible progress, then the install prompt.

The app downloads a full APK into private cache, verifies hash/size when provided, then asks the user to install through the system package installer. Updates are never installed silently.

Add the `apk_url` column on the server if it is not already present:

```sql
ALTER TABLE public.app_versions ADD COLUMN IF NOT EXISTS apk_url text;
```

## First-install welcome gift

On a genuinely fresh install (not an update from v14/v15), free users receive `welcome_gift_minutes` (default 360) once. The grant is stored as `welcome_gift_granted` and is not repeated after restart or Reset defaults. If `welcome_gift_enabled` is false, the normal `free_start_minutes` balance is used.

## Gaming Mode

The `gaming_mode` feature flag defaults on. Gaming Mode is free: when `gaming_free_unlimited` is true (default), the free-time timer does not run and a Gaming session is not disconnected for time. Free users see a connect interstitial, capped by `gaming_ad_cooldown_minutes` (default 10). `gaming_ad_interval_minutes` defaults to 0 (off). If no ad fills, connect still proceeds. Premium users see no ads.
