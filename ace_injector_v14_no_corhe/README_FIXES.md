# ACE Injector — build & change log

Package `vpn.aceinjector.by.toxicdeemodder` · debug build · minSdk 21 / target 34.
Deliverables: `ace-injector-debug-20261130.apk` (latest) and
`ace-injector-fixed.zip` (matching source).

**Install note:** each build here is signed with a different debug key —
uninstall the previous app before installing a new one, or Android refuses the
update.

## Building

1. Open the project folder in Android Studio (Gradle 8.x, AGP, JDK 17).
2. Supabase backend constants live in
   `app/src/main/java/com/nusantara/injector/util/StatsReporter.java`
   (`SUPABASE_URL`, `SUPABASE_KEY` — publishable key, safe for the client).
3. Google sign-in uses OAuth with PKCE and the deep-link redirect
   `aceinjector://auth/callback` (registered in Supabase Auth → URL settings;
   handled by `OnboardingActivity` in the manifest).
4. Premium codes: `supabase_schema.sql` contains the `redeem_premium_code`
   RPC and example codes; sell codes via WhatsApp/email.
5. `Build > Build APK(s)`.

## Premium model (single source of truth)

- `AccountManager.isPremium()` = `plan == "premium"` AND
  (`plan_expires_at` is 0/null OR in the future). Every feature in the app
  (ads, timers, locks, servers, fonts, DNS, hotspot…) goes through this one
  check; expired premium behaves exactly like free.
- The client **never** writes plan state. `plan` / `plan_expires_at` change
  only server-side: the Polar webhook or the `redeem_premium_code` RPC.
  The app reads them back via `SupabaseAccountClient.refreshPlan()`.

## November 30 — Polar subscription & feature round

1. **Subscribe in Account & Plan.** New card with
   "Subscribe to Premium": guests see "Sign in with Google to subscribe"
   (starts the sign-in flow; checkout is never opened for guests), signed-in
   users open the Polar checkout in the browser with their Google email
   URL-encoded as `customer_email`. Note shown under the button: "Pay with
   the same email you signed in with. Premium activates automatically."
2. **Plan auto-refresh.** `refreshPlan()` GETs
   `rest/v1/profiles?id=eq.<user_id>&select=plan,plan_expires_at` with
   `apikey` + `Authorization: Bearer <user access token>` (token auto-refresh
   first). Called on every resume of Account & Plan **and** the main screen.
   After returning from checkout the app polls every 5 s for up to 2 minutes,
   stops the moment premium appears and shows "Premium activated". A manual
   "I've paid, refresh" button does the same on demand.
3. **Premium check** — already the single `AccountManager.isPremium()` with
   expiry handling (see model above); "Premium until <date>" / "Lifetime"
   shows on the plan card via `PremiumGate.expiryLabel()`.
4. **No client-side plan writes** — verified across the codebase: the only
   profiles call is a GET; entitlement changes come from the webhook or the
   redeem RPC.
5. **Manage subscription** — "Manage subscription" link on the plan card
   (premium only) opens the Polar customer portal for cancel/card updates.
6. **DNS & Forwarding is premium.** UDP forwarding, UDP resolver, DNS
   forwarding and both custom resolvers now paywall non-members on change.
7. **Server list Free/Premium.** Servers carry a `tag` (`free`/`premium` —
   anything but "premium" counts as free). Premium rows show a gold star;
   free members who tap one get the paywall instead of the server. Caches
   (offline configs) carry the tag too.
8. **Six fonts + premium "App font" setting.** Poppins, Montserrat, Ubuntu,
   Merriweather, Quicksand, Comic Neue (all OFL/UFL) live in `res/font`.
   Settings → Appearance → "App font" (star-badged) switches the typeface
   app-wide by overlaying a font style onto the activity theme (day/night
   untouched) and restarting the app. Free members get the paywall.
9. **Star icon replaces "(Premium)" text tags.** New gold-star
   `ic_premium_badge`; every premium row in Settings shows the feature icon
   with the star badge overlaid, Advanced rows show the star inline, server
   rows carry the star. The "(Premium)" title suffixes are gone.

## November 30 — earlier fix round (also in this build)

1. Bottom sheets: opaque container background stripped → clean rounded
   corners over the blur veil.
2. Reward video: bundled promo clip now plays whenever the ad fetch fails or
   a remote clip errors (was: black screen).
3. Menu icons theme-aware (`colorIcon` + `app:iconTint`); `ic_settings`
   lost its hardcoded white tint.
4. Hotspot sharing, Hotspot settings, Smart data saving, Battery saver gated
   behind premium.
5. Timer: `ConnectionTimeManager.onState()` was never wired (time never
   drained) — now wired in both state listeners; tunnel stops at 0; connect
   blocked with the time-up sheet; one-shot notifications at 15 min / 5 min /
   time's up.
6. New screens follow the app theme: light `#EAEAEA`/white surfaces in day
   mode, black palette at night; theme-aware status/nav bars; Neuraprompt
   bubble follows too.
7. Server notifications: `POST_NOTIFICATIONS` check, monochrome
   `ic_nusantara` small icon, honest test-button feedback.

## Selling & plans

- Polar checkout link and customer-portal link are in
  `util/PolarBilling.java` (checkout product: `polar_cl_SuVck63UilY9gF9GoJDhKGsfVFGRea4in5Khx3TclEf`;
  portal: `polar.sh/alysium-corp-studio-za-inc/portal`).
- The Polar webhook must write `plan="premium"` (+ `plan_expires_at` for
  term plans, `null` for lifetime) into `profiles` keyed by the customer
  email — the app then picks it up on next resume/refresh.
- Redeem codes remain available as an alternative sales path.
