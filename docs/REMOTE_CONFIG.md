# ACE Injector v15 remote config and feature flags

The v15 app is offline-first. On startup it loads compiled defaults, then the last good cache, and never waits on the network. When any internet path is available (including through the app tunnel), it refreshes `feature_flags` and `remote_config` in the background.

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

The app reads only those seeded keys. No extra remote_config keys were added.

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

## Cache and refresh

- Last good JSON is stored in app files and `ace_injector_v15_prefs`.
- Invalid JSON is rejected and the previous cache is kept.
- Refresh happens on startup (if online), network changes, `SSH_CONECTADO`, and every 6 hours, with a 2-minute debounce.

## In-app updates

`app_versions` can include `apk_sha256`, `apk_size_bytes`, `release_notes`, and `rollout_percent`. The app downloads a full APK into private cache, verifies hash/size when provided, then asks the user to install through the system package installer. Updates are never installed silently.
