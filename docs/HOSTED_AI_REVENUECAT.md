# Fud AI — Hosted Plans, Credits & RevenueCat Setup (iOS + Android)

Fud AI keeps the **full app free with BYOK forever** on both platforms.

**Scope:** optional **Plus / Pro** + credit packs + tip jar ship on **iOS 7.0+** (RevenueCat + App Store) and **Android 7.2+** (RevenueCat + Google Play Billing 8). Both apps use the same RevenueCat project, entitlements, and offerings; the Worker counts both stores. Android tips moved from Ko-fi to Google Play in 7.2.

## Entitlements (RevenueCat)

| Entitlement ID | Plan | Daily hosted actions |
|----------------|------|----------------------|
| `plus` | Plus | 30 |
| `pro` | Pro | 60 (includes Plus tier) |

Configure **Pro** entitlement to include **Plus** in RevenueCat so upgrades behave correctly.

## Canonical catalog (CI)

Product IDs + RevenueCat entitlement/offering maps are also versioned under
[`store/catalog/`](../store/catalog/) for future GitHub Actions automation.
See [`store/README.md`](../store/README.md). Live store / RevenueCat sync stays
**off** until repository Variables are flipped (setup only by default).

## Product IDs (App Store / iOS)

### Subscriptions

| Product ID | Suggested price |
|------------|-----------------|
| `com.apoorvdarshan.calorietracker.plus.monthly` | $8.99 |
| `com.apoorvdarshan.calorietracker.plus.yearly` | $39.99 |
| `com.apoorvdarshan.calorietracker.pro.monthly` | $19.99 |
| `com.apoorvdarshan.calorietracker.pro.yearly` | $179.99 |

### Credit packs (consumables)

| Product ID | Credits | Suggested price |
|------------|---------|-----------------|
| `com.apoorvdarshan.calorietracker.credits.50` | 50 | $1.99 |
| `com.apoorvdarshan.calorietracker.credits.150` | 150 | $4.99 |
| `com.apoorvdarshan.calorietracker.credits.400` | 400 | $9.99 |

Credits persist across renewals/cancel; **v1 spends credits only while Plus/Pro is active**.

### Tips (unchanged on iOS)

| Product ID | Tier | Price |
|------------|------|-------|
| `com.apoorvdarshan.calorietracker.tip.snack` | Snack | $0.99 |
| `com.apoorvdarshan.calorietracker.tip.proteinshake` | Protein Shake | $2.99 |
| `com.apoorvdarshan.calorietracker.tip.lunch` | Lunch | $4.99 |
| `com.apoorvdarshan.calorietracker.tip.feast` | Feast | $9.99 |
| `com.apoorvdarshan.calorietracker.tip.supporter` | Supporter | $19.99 |

## Product IDs (Google Play / Android 7.2+)

Play caps product ids at **40 characters** and ids can never be reused, so the Play ids are short and live in each item's `play` block in `store/catalog/products.json`.

| Play product | Base plan | RevenueCat product id | Entitlement / package | Price |
|---|---|---|---|---|
| subscription `plus` | `monthly` (auto-renew, 1 month) | `plus:monthly` | `plus` / `$rc_monthly` | $8.99 |
| subscription `plus` | `yearly` (auto-renew, 1 year) | `plus:yearly` | `plus` / `$rc_annual` | $39.99 |
| subscription `pro` | `monthly` | `pro:monthly` | `pro` / `pro_monthly` | $19.99 |
| subscription `pro` | `yearly` | `pro:yearly` | `pro` / `pro_yearly` | $179.99 |
| one-time `credits_50` / `credits_150` / `credits_400` | — | same | none / `credits_*` on both offerings | $1.99 / $4.99 / $9.99 |
| one-time `tip_snack` / `tip_proteinshake` / `tip_lunch` / `tip_feast` / `tip_supporter` | — | same | none (bought by id) | $0.99 / $2.99 / $4.99 / $9.99 / $19.99 |

In RevenueCat, credit packs and tips must stay **consumable** (not "non-consumable") so they can be bought again. Plus ↔ Pro changes on Play use `oldProductId` + a replacement mode (upgrade: `CHARGE_PRORATED_PRICE`; downgrade or period change: `DEFERRED`), so a user is never billed for two subscriptions.

### Pro price increase (October 2026)

Pro's new-subscriber US prices are $19.99/month and $179.99/year. Preserve
existing subscribers' prices: use `preserveCurrentPrice: true` for App Store
subscription price increases, and leave Google Play's legacy price cohorts
in place without calling `migratePrices`. Use each store's equivalent regional
prices without lowering an existing regional price. Product IDs, entitlements,
and included usage stay the same. The apps display localized store prices;
changing this catalog alone does not update either store.

Google Play's price update was applied on October 17, 2026 (Asia/Kolkata).
App Store price increases are scheduled for October 18, 2026. Regional
equivalents vary by store; for example, the new India prices are ₹1,900/month
and ₹17,100/year on Play, and ₹1,999/month (unchanged) and ₹19,900/year on the
App Store.

### Android launch checklist (one time)

1. **Play Console:** payments profile active. Upload the first 7.2 AAB (with the Billing permission) to **closed testing** — products cannot be created before a billing build exists on a track.
2. **Play Console → Monetize:** create subscriptions `plus` and `pro`, each with auto-renewing base plans `monthly` and `yearly` at the prices above; create the one-time products `credits_50/150/400` and `tip_snack/proteinshake/lunch/feast`. Activate them. Add license testers.
3. **Google Cloud:** a service account for RevenueCat with the Play Developer API enabled, invited in Play Console with view financial data and manage orders/subscriptions permissions (credentials can take up to 36 h to activate).
4. **RevenueCat (same project as iOS):** add the Play Store app (`com.apoorvdarshan.calorietracker`), upload the service-account JSON, set up real-time developer notifications, import the Play products, attach `plus:*` to the `plus` entitlement and `pro:*` to `pro` (mirroring iOS), and add the Play products to the `plus` / `pro` offering packages listed below. Copy the `goog_…` public SDK key into the Android build.
5. **Worker:** deploy the version that counts `credits_*` (already in `web/hosted-ai-ledger.ts`) before the Android release.
6. Test real purchases from the closed-testing install, then promote.

## RevenueCat offerings (suggested)

Create separate offerings named **`plus`** and **`pro`** (iOS paywall looks up these identifiers). Include credit packs on those offerings (or the current offering) so the iOS credits sheet can load them:

| Package identifier | Product |
|--------------------|---------|
| `$rc_monthly` or `plus_monthly` | Plus monthly |
| `$rc_annual` or `plus_yearly` | Plus yearly |
| `pro_monthly` | Pro monthly |
| `pro_yearly` | Pro yearly |
| `credits_50` | 50 credits |
| `credits_150` | 150 credits |
| `credits_400` | 400 credits |

Legacy note: a single `default` offering alone is not enough for iOS subscribe flows.

### SDK keys

- **iOS:** `appl_…` public key in `calorietrackerApp.swift`
- **Android:** `goog_…` public key in `BuildConfig.REVENUECAT_API_KEY` (set in `android/app/build.gradle.kts`, or `revenuecat.google.api.key` in `local.properties` / `REVENUECAT_GOOGLE_API_KEY`). Empty = billing off and plans hidden. Debug variants use a RevenueCat **Test Store** key (`revenuecat.test.store.api.key`) because `.debug` packages cannot load Play products; never put a Test Store key in a release build (the SDK crashes on purpose).

## Hosted AI worker

See `services/hosted-ai/README.md`. Deploy secrets on the `fud-ai` worker:

- `REVENUECAT_API_KEY` — a key that can read `GET /v1/subscribers` (a v1 secret key, or the public SDK key; production uses the Android `goog_…` key). The Worker verifies each subscriber's entitlements and credit purchases with it. A v2 secret key is rejected (403) and breaks every hosted request. Verify a deploy with `scripts/hosted_ai_smoke.sh`.
- `GEMINI_API_KEY` — set at production time
- `DEEPGRAM_API_KEY` — set at production time

The app ships **no proxy secret**. It sends only its RevenueCat app user id (`X-Fud-User-Id`, anonymous `$RCAnonymousID:` form only — the app never calls `Purchases.logIn`); the Worker checks the plan with RevenueCat, caches it in D1, and meters usage in a server-side ledger. No RevenueCat webhook is needed. Because the id is the sole credential, the Worker treats it as a bearer token: guessable custom ids are rejected, nothing is charged before RevenueCat confirms the plan, and the residual leak-and-replay risk (with the App Attest follow-up that would close it) is documented in `services/hosted-ai/README.md`.

## Free actions and what is sold (9.2)

- **Without a plan:** 3 free hosted actions, once (not per day), for text and photo
  analysis only (`/generate`; Coach on `/gemini` needs a plan). The Worker counts them on the ledger row
  under the fixed `usage_day` `free-scans` and reports them as plan `none`,
  `dailyLimit` 3. Transcription and live voice still need a plan. When they are used
  up the Worker answers `403 subscription_required` and the apps show the plans.
- **Shared budget:** app user ids are anonymous, so free actions also draw on one
  per-UTC-day budget across everyone (`hosted_ai_free_budget`, 900 a day unless the
  Worker variable `HOSTED_AI_FREE_DAILY_BUDGET` says otherwise). Past it, or when the
  budget cannot be read, no free action is handed out.
- **Plus only:** the apps offer Plus (monthly and yearly, yearly first). Pro is no
  longer offered; its products, entitlement and limits stay for existing subscribers
  and restores.
- **BYOK is unchanged:** free, unlimited on the user's own key, nothing locked.

## Metering rules (enforced by the Worker)

One shared daily pool per subscriber, keyed by RevenueCat app user id and reset at **midnight UTC**. Every upstream call the Worker makes on the user's behalf costs one action:

| Action | Cost |
|--------|------|
| Photo/text food, workout AI, what-if, allergens, ingredient AI, reprocess, manual recalculate (per LLM call) | 1 |
| Voice food (Deepgram + LLM) | 2 |
| Coach message | 1 per Gemini round — a reply that needs tool calls costs one action per round |

**Not counted:** Adaptive Goals, onboarding goal calc, barcode, Health, widgets, BYOK traffic.

Spend order: **daily allowance → credit bank → `402 quota_exceeded` → soft paywall**.

Credits are reconciled from RevenueCat `non_subscriptions` by transaction id (App Store and Google Play ids), so a transaction is counted once per ledger row. Spent credits are tracked per anonymous app user id, so a restore onto a new id can show previously spent credits again depending on RevenueCat's restore behavior. The iOS and Android apps only cache the numbers the Worker returns (`X-Fud-Quota-*` headers) for display and force a re-verification (`GET /quota?refresh=1`) right after a purchase or restore.

## Store copy notes

- Free forever = full tracker + BYOK (both platforms)
- Optional Plus/Pro + credits = hosted convenience on iOS (App Store) and Android 7.2+ (Google Play)
- Tip jar on both platforms through the store (Android moved off Ko-fi in 7.2)

## Three-day yearly trials (8.1; discontinued for new signups in 8.1.1)

As of November 6, 2026, remove the introductory offers on Apple and deactivate
`three-day-trial` on both Play yearly base plans. Do not recreate or activate
these offers during releases. New subscriptions use the regular store price.
The offer-driven paywall hides trial copy when no eligible offer is returned.
The separate 9.0 invitation is shown once to existing users after checking
that they have no active subscription and that paid plans are available.
It includes former subscribers even if Hosted AI is still selected. It
does not advertise a trial or replay older launch prompts.
Keep the entitlement, quota, and reminder handling below for trials that
were already started.

Historical configuration:

Only Plus yearly and Pro yearly receive a three-day introductory free trial.
Monthly plans remain unchanged. Eligibility comes from the stores: iOS checks
RevenueCat introductory-offer eligibility in the subscription group; Android
uses the eligible default offer returned by Play. Configure Play acquisition
eligibility as never having had any subscription in this app, not just the
selected product. This is store-account eligibility, not a guarantee of one
trial per human across stores.

During a verified trial, both plans receive 20 AI actions per UTC day. Plus
receives 120 voice seconds per UTC day; Pro receives 300. UTC midnight resets
can occur on four dates during a 72-hour trial; do not advertise a fixed total.
Purchased credits cover excess usage at the existing rates. Trial expiry alone
never unlocks paid quotas: RevenueCat must confirm the paid entitlement.
Paid voice uses a fresh calendar-month allowance after conversion; actions
already used that UTC day count toward the normal paid daily limit.

Migration `0006_hosted_ai_trials.sql` stores the verified trial expiry. The
existing seven-character voice period key uses `TYYMMDD` during trials and
`YYYY-MM` for paid months. Clients treat it as an opaque usage-period key.
Verification races remain monotonic and credit balances survive conversion.

The paywall shows trial wording only for an eligible three-day yearly offer,
with localized annual price, automatic renewal, trial quotas, and cancellation
terms. Fresh installs mark the 9.0 paid-plan invitation seen during onboarding.
Existing subscribers are skipped; failed entitlement checks and unavailable
paid offerings leave the invitation pending for a later launch.

Settings displays the trial end date. A local reminder is scheduled roughly
24 hours before renewal if notification permission already allows delivery.
It is best effort, not a billing guarantee; cancellation observed by the app
removes it. Android inexact alarms may be delayed or removed by reboot until
the app refreshes the entitlement again.

Rollout: apply the D1 migration, deploy and verify the Worker, release the
trial-aware apps, then enable the store offers. Do not activate the offers
before the app update is available. Validate sandbox eligibility, cancellation,
restore, conversion, and depleted-allowance top-ups before activation. Do not
use real customer purchases for tests.
