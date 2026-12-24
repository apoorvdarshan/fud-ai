# Store releases

Fud AI's App Store and Google Play releases run on
[apoorvdarshan/store-release](https://github.com/apoorvdarshan/store-release), a
shared set of reusable workflows and Python tooling that started as this
repository's own pipeline. Three thin caller workflows pin it by commit SHA, with
the version in a `# vX.Y.Z` comment: **v0.6.0**
(`ef647eae9a28a7d190e45f59c6a2114d88f4a55a`).

| Workflow | Trigger | What it does |
|----------|---------|--------------|
| [`ios-release.yml`](../.github/workflows/ios-release.yml) | `ios-v<version>` tag, e.g. `ios-v9.2.0` | **release run**: does whatever the current switches allow (see below); the tag must equal `MARKETING_VERSION` |
| | **Run workflow** | validation only: archive, cloud-signed export and App Store Connect validation of the IPA, plus a read-only store plan. Never uploads, whatever the switches say |
| [`android-release.yml`](../.github/workflows/android-release.yml) | `android-v<version>` tag, e.g. `android-v9.2.0` | **release run**: does whatever the current switches allow; the tag must equal `versionName` |
| | **Run workflow** | validation only: the signed AAB and APK, verified, plus a read-only store plan. Never uploads, signs with Sigstore or releases, whatever the switches say |
| [`store-checks.yml`](../.github/workflows/store-checks.yml) | **Run workflow** | checks the store data, [`store-release.toml`](store-release.toml) and the callers against the pinned version. Never uploads |

**Pushing a tag can publish.** With the repository variables listed below,
an `ios-v*` tag submits the version for App Review
and releases it automatically once Apple approves, and an `android-v*` tag rolls the
build out on Play production. Check the live values before tagging
(`gh variable list`, or a **Run workflow** store plan).

**Nothing reaches a store unless its switch is on**, and merging never releases:
only a tag push does. The callers are rendered by store-release
(`run.py callers render`); Store checks fails when one is edited by hand or pins
anything but a store-release release. Update all three pins together, by hand:
this repository has no Dependabot configuration for these pins. The pinned generator
requires push and pull request triggers for Store checks, so the configured
path filters exclude every file. Use **Run workflow** to start it manually.

How the pipeline behaves is documented in store-release (v0.6.0):
[switches](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/switches.md),
[secrets](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/secrets.md),
[jobs and checks](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/workflows.md),
[store plan](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/plan.md),
[re-runs](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/rerun.md),
[verifying downloads](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/verification.md),
[the config file](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/config.md)
and [how a new release reaches an app](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/release-process.md#how-apps-receive-a-release)
(it describes a Dependabot bump PR; here, make the same pin change by hand and follow
the same validation steps).
This file keeps only Fud AI's own facts.

## What this repository keeps

- [`store-release.toml`](store-release.toml): where the store files are and Fud AI's
  fixed identities: bundle id and package `com.apoorvdarshan.calorietracker`, App
  Store Connect app `6758935726`, team `23RV7FYH36`, the Xcode to build with, and the
  pinned Android upload certificate.
- The switches (repository variables) and credentials (repository secrets) below.
- The store text: [`APPSTORE.md`](../APPSTORE.md) (App Store listing and What's
  New), [`PLAYSTORE.md`](../PLAYSTORE.md) (Play listing and What's New) and
  [`RELEASE_NOTES.md`](../RELEASE_NOTES.md) (GitHub Release bodies).
- The catalog, screenshots and images under `store/`, and Fud AI's own catalog rules
  in [`scripts/ci/check_catalog.py`](../scripts/ci/check_catalog.py).
- The gates a tag run must pass first: [`ios-tests.yml`](../.github/workflows/ios-tests.yml)
  (iOS unit and UI tests; a test bundle that runs no tests fails) and
  [`quality.yml`](../.github/workflows/quality.yml) (web checks, Android unit tests,
  Release lint and APK, and both emulator UI test shards). iOS tags need both;
  Android tags need Quality checks.

## Current switches

Repository **Variables** (Settings → Secrets and variables → Actions → Variables),
as read with `gh variable list` on 2026-12-24. This is a snapshot: the live variables
always win, so re-check them before tagging. Missing means off; any value other than
`true/false/yes/no/on/off/1/0` fails the run.

| Variable | Value |
|----------|-------|
| `IOS_RELEASE_AUTOMATION` | `true` |
| `IOS_CREATE_VERSION` | `true` |
| `IOS_UPLOAD_BUILD` | `true` |
| `IOS_UPLOAD_LISTING`, `IOS_UPLOAD_WHATS_NEW` | `true` |
| `IOS_UPLOAD_SCREENSHOTS`, `IOS_UPLOAD_CREATIVE_ASSETS` | `true` |
| `IOS_SUBMIT_REVIEW` | `true` |
| `IOS_PUBLIC_RELEASE` | `true` |
| `IOS_BUILD_POLL_SECONDS`, `IOS_BUILD_WAIT_MINUTES` | not set (30 s, 120 min) |
| `ANDROID_RELEASE_AUTOMATION` | `true` |
| `ANDROID_UPLOAD_LISTING`, `ANDROID_UPLOAD_WHATS_NEW` | `true` |
| `ANDROID_UPLOAD_SCREENSHOTS` | `true` |
| `ANDROID_PRODUCTION_ROLLOUT` | `true` |
| `ANDROID_INTERNAL_TESTING`, `ANDROID_CLOSED_TESTING` | `false` |
| `STORE_SYNC_REVENUECAT` | not set (off; on fails the run, since RevenueCat sync is not implemented) |

With these values, a matching tag starts a production release once checks pass:

- An `ios-v<version>` tag creates that App Store version when App Store Connect does
  not have it yet, builds, signs and uploads the binary, and waits until App Store
  Connect has processed it. It then updates the listing and What's New from
  `APPSTORE.md`, replaces each screenshot set whose files differ, attaches the header
  and search results images to the same review submission (`review_mode =
  "with-version"`), and submits the version, with the catalog's Ready-to-Submit
  products, for App Review. Release is set to automatic after approval, so **the
  version goes live as soon as Apple approves it**. The GitHub Release
  `iOS <version> (build N)` is created, marked Latest when it is the highest iOS version.
- An `android-v<version>` tag builds, verifies and Sigstore-signs the AAB and APK,
  updates the Play title, short and full description from `PLAYSTORE.md`, **uploads
  the build to the Play production track** with What's New from `PLAYSTORE.md`, and
  creates the GitHub Release marked Latest (when it is the highest version). Play
  phone screenshots are replaced too. Confirm availability separately after Google Play review.

Each **Run workflow** prints this plan for the switches as they are at that moment
(the `store-plan` job's summary). For an upload-only or testing release, turn the
relevant switches off before pushing the tag (for example `IOS_SUBMIT_REVIEW`, or
`ANDROID_PRODUCTION_ROLLOUT` in favour of `ANDROID_INTERNAL_TESTING`), and leave them
alone until that run has finished.

The October 21, 2026 snapshot described an iOS build upload and an Android
listing update with a GitHub pre-release. Both stores now have production enabled.

## Secrets

| Secret | Used for |
|--------|----------|
| `APP_STORE_CONNECT_API_KEY_ID` | Admin-role App Store Connect API key: build numbers, cloud-managed distribution signing, upload, build readiness, listing, review |
| `APP_STORE_CONNECT_ISSUER_ID` | Its issuer |
| `APP_STORE_CONNECT_API_KEY_P8` | Its private key (`.p8` body) |
| `IOS_DEV_SIGNING_P12_BASE64` | The CI Apple Development identity (base64 `.p12`) that signs the archive; App Store signing happens at export with Apple's cloud-managed certificate |
| `IOS_DEV_SIGNING_P12_PASSWORD` | Its password |
| `ANDROID_KEYSTORE_BASE64` | base64 of `fudai-release.jks`, the upload keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Upload key alias (`fudai`) |
| `ANDROID_KEY_PASSWORD` | Upload key password |
| `PLAY_SERVICE_ACCOUNT_JSON` | JSON key of the `play-publisher` service account (shared by the owner's Android apps): Play listing, uploads, track read-back and the read-only Play checks |

The callers pass each reusable workflow exactly the secrets it declares, by name
(never `secrets: inherit`). `GRADLE_ENCRYPTION_KEY` belongs to Quality checks, not
to the store pipeline. `REVENUECAT_SECRET_API_KEY` is reserved for catalog
automation that does not exist yet and is not set.

The CI Apple Development identity is certificate "Apple Development: Created via
API", ID `NVNGDQGCKK`, **expiring 2027-10-14**. The same identity signs the archives
of Verceltics, Abysm, iitjee, Quit All, Scowld and Sesslet (per store-release
v0.6.0's provenance notes), because Apple allows one
API-created development certificate per API key. Renewing it:
[the shared CI signing identity](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/provenance.md#facts-that-only-concern-the-six-apps);
giving another app repository a copy without the private key leaving GitHub:
[sharing one development identity](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/secrets.md#sharing-one-development-identity-across-your-apps).
When it is replaced, update both `IOS_DEV_SIGNING_*` secrets here and in every
repository listed above.

The Android upload certificate is pinned as `android.upload_cert_sha256` in
[`store-release.toml`](store-release.toml) (`35d739f4…f704e0`, the certificate every
Fud AI release since 1.0.0 is signed with). A run fails before anything is signed or
published when `ANDROID_KEYSTORE_BASE64` holds any other key. After a Play upload-key
reset, change the pin in the same change as the new keystore secret.

## Release procedure

1. Keep `APPSTORE.md`, `PLAYSTORE.md` and `RELEASE_NOTES.md` in sync. The tag's
   `## ios-v<version>` / `## android-v<version>` section of `RELEASE_NOTES.md` becomes the
   GitHub Release body; a tag without one gets GitHub's generated notes, and an
   empty or duplicated section fails the run. Store What's New comes from the What's
   New blocks in `APPSTORE.md` and `PLAYSTORE.md`, and is read (and checked, before
   anything is built) only when its switch is on; the listing text likewise.
2. Bump the version: iOS `MARKETING_VERSION`; Android `versionName` and a
   `versionCode` higher than any Play has seen and than every earlier `android-v*`
   GitHub Release's.
3. iOS: the listing, What's New, screenshot, image and review switches need the App
   Store version to exist. With `IOS_CREATE_VERSION` on, the tag run creates it.
4. Run **iOS Release → Run workflow** and **Android Release → Run workflow**. Both
   only validate. Apple refuses versions it has already approved, so while the
   project still has the released version, set the iOS run's `marketing_version` to
   the next one (e.g. `9.3.0` while the project is on the released 9.2.0); the build
   is validated as that version without changing the project. Read each `store-plan`
   job's summary: it lists every write the tag run would make with the current
   switches, and anything that would stop it.
5. Decide what the tag should do and set the switches to match **before** tagging
   (see [Current switches](#current-switches)). With today's values the tag submits
   iOS for review with automatic release and rolls Android out to production.
6. Check that the commit you tag passed **Quality checks** and, for iOS, **iOS
   tests** (start both with **Run workflow**). The tag run repeats them and
   builds nothing if one fails.
7. Push `ios-v<version>` / `android-v<version>`, one tag at a time (GitHub creates no
   push events when more than three tags are pushed at once).
8. If a later step fails, fix the cause and use **Re-run failed jobs**
   ([re-runs](https://github.com/apoorvdarshan/store-release/blob/v0.6.0/docs/rerun.md)).

**Xcode Cloud** no longer builds Fud AI: its tag-triggered "Release" workflow was
removed in App Store Connect. Xcode Cloud triggers live in App Store Connect, not in
this repository, so a switch here cannot stop one; never re-create an `ios-v*` Xcode
Cloud workflow, or both pipelines would upload a build for the same tag.

## Export compliance (iOS)

[`ios/calorietracker/Info.plist`](../ios/calorietracker/Info.plist) declares
`ITSAppUsesNonExemptEncryption` = `false`, so no build waits for a manual answer in
App Store Connect. `NO` is right while the app only uses exempt encryption: HTTPS
(Apple's networking and the RevenueCat SDK), Keychain, iOS Data Protection, SHA-256
for download and backup integrity, and Apple's system crypto. If the app ever adds
its own encryption, set it to `YES`, add `ITSEncryptionExportComplianceCode` with
the code App Store Connect issues, and change `ios.export_compliance` in
[`store-release.toml`](store-release.toml) in the same change: Store checks and
every iOS release run fail while the project declares anything other than that pin,
and the archived app is checked again right after archiving.

## Catalog

- [`catalog/products.json`](catalog/products.json): App Store and Play product ids
  (4 subscriptions, 3 credit packs, 5 tips).
- [`catalog/revenuecat.json`](catalog/revenuecat.json): RevenueCat entitlements
  (`plus`, `pro`) and offerings.

Product ids stay aligned with
[`docs/HOSTED_AI_REVENUECAT.md`](../docs/HOSTED_AI_REVENUECAT.md). store-release
checks the shared rules (every id starts with `com.apoorvdarshan.calorietracker.`,
ids are unique, Play ids and base plans are valid); Fud AI's own rules (the `plus`
and `pro` entitlements and offerings, their packages and credit packs, Pro including
Plus, only subscriptions unlocking an entitlement) are
[`scripts/ci/check_catalog.py`](../scripts/ci/check_catalog.py), which store-release
runs as a `catalog.checks` hook wherever the catalog is checked.

With `IOS_SUBMIT_REVIEW` on, a release submits the version together with the
catalog's subscriptions that are `READY_TO_SUBMIT` (or `DEVELOPER_REJECTED`, which
attaching the version clears) as `subscriptionVersion` items of the version's review
submission, so a first-time subscription ships with a version. Credit packs and tips
that are `READY_TO_SUBMIT` go through `inAppPurchaseSubmissions`, which sends a
product to App Review at once, so they are submitted only after the final build and
selection recheck. Only products listed in `products.json` are ever submitted.

## Store files

```
store/screenshots/     # listing images used for uploads
  ios/                 # 8 App Store iPhone screenshots, 1320×2868, NN-name.png (APP_IPHONE_67)
  ipad/                # 8 App Store 13" iPad screenshots, 2064×2752 (APP_IPAD_PRO_3GEN_129)
  iphone-duo/          # 10 App Store iPhone Duo screenshots (APP_IPHONE_DUO): 5 outer 1398×2034 and 5 inner 2007×2853, alternating
  watch/               # 1 Apple Watch screenshot, 422×514 (WATCH)
  play/                # 8 Play phone screenshots, 1080×1920 (already 9:16; pad_to_9_16 is on)
store/creative/ios/    # App Store product page images (Asset Library)
  header/              # one header PNG, exactly 3840×1646
  search-results/      # one search results PNG or JPEG, 3:2, 1920 to 3840 wide
store/graphics/play/
  feature-graphic.png  # Play feature graphic, 1024×500, uploaded by hand
```

Each screenshot upload replaces that store's set with these files, so to change a
listing, replace the files here first. The release configuration in
[`store-release.toml`](store-release.toml) marks the iPhone, iPad and iPhone Duo
sets `required = true` (Watch is optional), so all three must be present. Website and
README screenshots live in [`web/assets/screenshots/`](../web/assets/screenshots/);
promo, social and launch graphics do not belong in the repository.

## Header and search results images (iOS)

The product-page header (`fud-ai-header-2026-12.png`) and search-results image
(`fud-ai-search-2026-12.png`) go up with the first iOS release after 9.2.0.
Store-release matches assets in App Store Connect's Asset Library by file name and byte size, so
`ios.creative.sizes` in [`store-release.toml`](store-release.toml) pins both.
Update the pin in the same change when replacing either file.

With `IOS_UPLOAD_CREATIVE_ASSETS` and `IOS_SUBMIT_REVIEW` both on, the
`with-version` review mode adds new artwork to the app version's App Review
submission. With app review off, the artwork uses its own submission. With artwork
off, the app can be submitted on its own. Approved artwork is placed while the
version can be edited.

## Verifying Android downloads

Releases after `android-v7.2` are built and signed by store-release's
`android-publish.yml`; pin this repository as well, because every app that uses
store-release shares that signer:

```bash
cosign verify-blob fudai-vX.Y.apk --bundle fudai-vX.Y.apk.sigstore.json \
  --certificate-identity-regexp '^https://github\.com/apoorvdarshan/store-release/\.github/workflows/android-publish\.yml@[0-9a-f]{40}$' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com \
  --certificate-github-workflow-repository apoorvdarshan/fud-ai
gh attestation verify fudai-vX.Y.apk --repo apoorvdarshan/fud-ai \
  --signer-workflow apoorvdarshan/store-release/.github/workflows/android-publish.yml
```

`android-v7.0` through `android-v7.2` were signed by this repository's own
`android-release.yml`:

```bash
cosign verify-blob fudai-vX.Y.apk --bundle fudai-vX.Y.apk.sigstore.json \
  --certificate-identity 'https://github.com/apoorvdarshan/fud-ai/.github/workflows/android-release.yml@refs/tags/android-vX.Y' \
  --certificate-oidc-issuer https://token.actions.githubusercontent.com
gh attestation verify fudai-vX.Y.apk --repo apoorvdarshan/fud-ai \
  --signer-workflow apoorvdarshan/fud-ai/.github/workflows/android-release.yml
```

Earlier Android releases have no Sigstore bundle.

## Checking locally

With Python 3.11 or later (CI uses 3.13), from the repository root:

```bash
git clone --branch v0.6.0 https://github.com/apoorvdarshan/store-release ../store-release
python3 -I -u ../store-release/run.py --app-root . config check --files
python3 -I -u ../store-release/run.py --app-root . catalog check
python3 -I -u ../store-release/run.py --app-root . listing prepare --platform all --out /tmp/listing
python3 -I -u ../store-release/run.py --app-root . whats-new prepare --platform all --tag dry-run --out /tmp/whatsnew
IOS_SUBMIT_REVIEW=maybe python3 -I -u ../store-release/run.py print-switches --platform all   # shows INVALID
```

These read only this checkout and call no store API.
