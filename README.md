# PS5 Restock · Hamilton (Android)

Instant alarm-style alerts when a PS5 is in stock **at base retail price**, from the retailer itself
(no marketplace scalpers), for **delivery** and **pickup near Hamilton, ON**.

## What it checks

| Source | Delivery | Pickup (Hamilton) | How |
|---|---|---|---|
| Best Buy | ✅ | ✅ every Best Buy / Best Buy Express within your radius (default 15 km: Jackson Square, Lime Ridge, Ancaster, Stoney Creek, Burlington, airport kiosk) | bestbuy.ca JSON API; finds new PS5 SKUs automatically |
| Walmart | ✅ | ✅ your selected store | walmart.ca page data; only items **sold by Walmart** |
| Amazon.ca | ✅ | — | product pages; only when **Amazon.ca** is the seller |
| NowInStock (backup) | ✅ | — | nowinstock.net Canadian PS5 tracker |
| Your pages | ✅/✅ | you choose | any product page (Staples, Costco, EB Games, Canadian Tire, Toys R Us, PlayStation Direct, Superstore…) |

Base prices (editable in Settings), Canada, Nov 2026: Digital **$749.99**, Disc **$819.99**, Pro **$1,099.99**,
plus an editable allowance (default $75) for official Sony bundles.

## Install

1. Download `app-debug.apk` (from the GitHub Actions run "Build APK" → artifact, or the file shared with you).
2. Open it on your phone and allow "install unknown apps".
3. Open the app → allow notifications → Settings → **Allow background running**.
4. Turn on **monitoring** on the Stock tab. Use **Send a test alert** to hear the alarm.

## Tips

- If a source says **Blocked**, tap "Open in app browser" on the Sources tab, pass the check once; the
  background checker reuses those cookies.
- For Walmart pickup at a Hamilton store, open Walmart from the Sources tab and choose your store.
- Add any retailer: open its PS5 page in the app browser and tap **Watch this page**, or share the link
  to the app from Chrome.

## Build

`./gradlew testDebugUnitTest assembleDebug` (JDK 17+, Android SDK 35).
