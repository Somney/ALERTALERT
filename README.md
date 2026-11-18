# PS5 Restock (Android)

Instant alarm-style alerts when a PS5 is in stock **at base retail price**, sold by the retailer
itself (no marketplace scalpers), for **delivery** and **pickup near you**, anywhere in
**Canada or the US**.

## Setup is one step

On first launch, enter your **postal code** (Canada) or **ZIP** (US). The app works out the country
and your town, then picks the stores, the base prices and the nearby pickup locations
automatically. Change it any time in Settings; moving to the other country switches everything
over.

## What it checks

| | Canada | United States |
|---|---|---|
| Best Buy | ✅ direct: delivery + pickup at every store in your radius | via NowInStock (online) or add the page |
| Walmart | ✅ walmart.ca: delivery + pickup | ✅ walmart.com: delivery + pickup |
| Amazon | ✅ amazon.ca, sold by Amazon only | ✅ amazon.com, sold by Amazon only |
| NowInStock tracker | ✅ Canadian page | ✅ US page (Best Buy, Amazon, Newegg, Sam's Club, Walmart) |
| Your pages | Staples, Costco, EB Games, Canadian Tire, Toys R Us, PS Direct… | Target, GameStop, Best Buy, Costco, Sam's Club, Newegg, PS Direct… |

Default base prices (editable), Nov 2026, plus an allowance (default $75) for official bundles:

| | Digital | Disc | Pro |
|---|---|---|---|
| Canada (CAD) | $749.99 | $819.99 | $1,099.99 |
| US (USD) | $599.99 | $649.99 | $899.99 |

## Install

1. Download `app-debug.apk` (GitHub Actions "Build APK" artifact, or the shared file).
2. Open it on your phone and allow "install unknown apps".
3. Enter your postal code / ZIP → allow notifications → Settings → **Allow background running**.
4. Turn on **monitoring** on the Stock tab. **Send a test alert** to hear the alarm.

## Tips

- If a source says **Blocked**, tap "Open in app browser" on the Sources tab and pass the check
  once; the background checker reuses those cookies.
- For Walmart pickup, open Walmart from the Sources tab and choose your local store.
- Add any retailer: open its PS5 page in the app browser and tap **Watch this page**, or share
  the link to the app from Chrome.

## Build

`./gradlew testDebugUnitTest assembleDebug` (JDK 17+, Android SDK 35).

## Publishing (public download link)

Releases are built, signed and published by `.github/workflows/release.yml`.

One-time setup:
1. Make the repo public (Settings → General → Danger Zone → Change visibility), or people can't download.
2. Add 4 secrets under Settings → Secrets and variables → Actions: `RELEASE_KEYSTORE_BASE64`,
   `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`.
   Keep the keystore and its password safe: every update must be signed with the same key.

Each release: Actions → **Release** → Run workflow → enter a version (e.g. `2.1`).
The permanent download link for the newest version is:

    https://github.com/Somney/ALERTALERT/releases/latest/download/PS5-Restock.apk
