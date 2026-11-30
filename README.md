# SFL Farm Watch — Sunflower Land timers, EUR/USD and FLOWER/USD for Wear OS

> **Unofficial fan project. Not affiliated with, endorsed by, or connected to Sunflower Land or its developers.**
> "Sunflower Land" and its artwork belong to their owners. This repository contains **no game art**
> (the icons are simple placeholders, see [docs/CUSTOM_IMAGES.md](docs/CUSTOM_IMAGES.md)).
> Use it at your own risk; it only *reads* data and never plays the game for you.

Greek version: [README.el.md](README.el.md)

## What it does

A phone app and a Wear OS watch app that provide **complications** (small widgets) you can put on a watch face made
with Samsung **Watch Face Studio** (WFS) — or pick in the normal Wear OS "Customize" menu of any face:

| Complication ("data source" name) | Type | Shows |
|---|---|---|
| **Farm Wood (trees)** | small image + short text | tree icon + `Ready!` or a countdown (e.g. `54m`, `3h 51m`) |
| **Farm Gold (rocks)** | small image + short text | same for your gold rocks |
| **Farm Iron** | small image + short text | same for iron |
| **Farm Crimstone** | small image + short text | same for crimstone |
| **Farm Iron+Crimstone icons** | small image | ONE picture with the iron rock on top and the crimstone below (each in its ready/waiting state) |
| **Farm Iron+Crimstone text** | short text (text + title) | text = iron time, title = crimstone time |
| **EUR/USD** | short text | text `1.09`, title `€/$` |
| **EUR/USD with €/$** | short text | one piece of text `€/$ 1.09` |
| **FLOWER/USD** | short text | text `0.1167`, title `FLOWER` (price of the Sunflower Land FLOWER token in US dollars) |

Tap any farm complication to refresh everything right away.

How the pieces fit:

```
Sunflower API  ─┐
FX + FLOWER   ──┼──►  phone app (every 15 min / on tap) ──Data Layer──►  watch app ──►  complications
                │                                                     ▲
                └─────────────  tap on the watch  ──MessageClient─────┘
```

The phone does all internet work, so the watch never needs Wi-Fi. Your API key never leaves the phone
(it is stored encrypted in the phone app and sent only to `api.sunflower-land.com`).

## Requirements

* Works with a Wear OS 3+ watch and an Android phone, paired and connected over Bluetooth.
* A Sunflower Land farm, its **farm ID**, and a **community API key** (below).
* To build: JDK 17 and the Android SDK (platform 34). To install: `adb` or **Wear Installer 2** (or a similar app).
* For the watch face: Samsung Watch Face Studio on a PC (free).

## 1. Get your farm ID and API key

* **Farm ID**: the number shown next to your name in the game (Settings → ⋯ menu).
* **API key**: a personal key for the Sunflower Land *community API*; it looks like `sfl.…`. In the game open the
  settings / *Developer options* and follow the instructions there (the menu wording changes between game versions —
  check the official docs at <https://docs.sunflower-land.com>). At the time of writing the community API only works
  for farms with **VIP** and a high enough Bumpkin level; if the key is rejected (`KEY? (401)` in the app), that is the
  usual reason.
* **Treat the key like a password**: never post it, never put it in code, never commit it. If it leaks, regenerate it in the game.

You enter both in the **phone app** (step 3). They are not part of the code.

## 2. Build or get the APKs

```bash
git clone <this repository>
cd sfl-watch
echo "sdk.dir=/path/to/Android/sdk" > local.properties
./gradlew :mobile:assembleDebug :wear:assembleDebug
# phone: mobile/build/outputs/apk/debug/mobile-debug.apk
# watch: wear/build/outputs/apk/debug/wear-debug.apk
./gradlew :mobile:testDebugUnitTest      # ready-time unit tests (synthetic farm data)
```

The debug APKs are signed with your own local Android debug key — no signing key is in this repository.
When you later install a version built with a *different* key you must uninstall the old one first.

## 3. Install and set up

1. Install the **phone APK** on the phone (open the file, allow "install unknown apps").
2. Install the **watch APK** on the watch, e.g. with *Wear Installer 2* (enable ADB debugging / wireless debugging on the watch), or
   `adb connect <watch-ip>:<port>` then `adb -s <watch-ip>:<port> install wear-debug.apk`.
3. Open the **SFL Farm Watch** app on the phone, paste your **API key**, type your **farm ID**, press **Save + sync now**.
   The status text should say `FARM OK (… trees, … gold, …)`, `FX OK …` and `FLOWER OK …`.
4. Keep the watch connected to the phone. Done — the data is pushed to the watch every 15 minutes.

Phone status messages: `NO KEY`, `NO FARM ID`, `KEY? (401/403)` (key wrong, expired or VIP/level missing),
`FARM BLOCKED (403/1010)` (Cloudflare blocked the client, see Troubleshooting), `FARM ERROR …` (network).

## 4. The farm timers

**Sources:** Wood, Gold, Iron, Crimstone, plus the combined *Iron+Crimstone icons* / *Iron+Crimstone text* pair.

**How the "ready" time is computed.** The game stores *when* each tree/rock was last chopped/mined and how long it takes
to recover; the app re-implements that logic (based on the public game source) on the phone:

1. **Start**: `choppedAt` / `minedAt` of every node.
2. **Base duration** (in this order): the node's own `baseDurationMs` if the game stores it → else the legacy `boostedTime`
   (a complete cycle, no extra windows) → else inferred from the **permanent boosts** you own.
   Nominal base times are: trees 2 h, gold 24 h, iron 8 h, crimstone 24 h; permanent boosts shorten them, for example
   the Apprentice/Foreman Beaver and Tree Charge for trees, Midas Sprint/Rush and the Pickaxe Shark for gold (also when worn
   by a farm hand), Iron Hustle for iron, Crimstone Clam/Amulet and Fireside Alchemist for crimstone.
3. **Temporary boosts** (time windows) are applied only while they are active: Super Totem / Time Warp Totem (2×, merged,
   they do not stack), Timber Hourglass (trees), Ore Hourglass and Mole Shrine (gold, iron; crimstone: Mole Shrine only),
   Badger Shrine (trees). A window runs from when the item was placed until it expires; the app uses the game's
   own expiry times and `boostHistory`. Only the part of the recovery inside the window gets sped up.
4. The result is one **ready time per node**; the complication shows the earliest one and `Ready!` when it has passed.

The numbers can change when the game is updated. If a time is a couple of minutes off from the game, please open an issue
with the debug text from the phone app (it lists the base time and active windows, no secrets).

**On the watch:** the countdown is a native Wear OS countdown, so it **ticks down by itself** without any data, and switches to
`Ready!` and to the "ready" icon at the exact second (timeline entries). The phone **syncs every 15 minutes** (the minimum
Android allows for periodic jobs). You only need fresh data after you chop/mine something.

**Tap to refresh:** tapping any farm complication opens an invisible screen that vibrates briefly, shows `↻`, and asks the
phone to fetch the farm, EUR/USD and FLOWER right away, then updates **all** complications. To protect the API there is a
**60-second cooldown**: taps within a minute of the last real fetch just re-send the data already on the phone.
If the phone is not reachable you see `↻ phone not reachable` and the last data stays on screen.

## 5. EUR/USD and FLOWER/USD

* **EUR/USD** (two variants: number with title `€/$`, or one text `€/$ 1.09`). Fetched on the phone about once an hour (and on
  tap), first source that answers wins: Kraken public ticker (mid of bid/ask) → Coinbase exchange rates → Frankfurter (ECB reference rates).
  No account or key.
* **FLOWER/USD**: the price of the FLOWER token (Base) in US dollars, shown with 4 decimals (`0.1167`), title `FLOWER`.
  Fetched on every 15-minute sync and on tap, first source that answers wins, all keyless:
  1. CoinGecko `GET https://api.coingecko.com/api/v3/simple/price?ids=flower-2&vs_currencies=usd`
  2. sfl.world `GET https://sfl.world/api/v1.1/exchange` (field `sfl.usd`; the field name is a leftover from the old SFL token, same price)
  3. DexScreener token pairs for the FLOWER contract on Base (highest-liquidity pair)

  Prices are informational, delayed by up to 15 minutes, and not financial advice. Public APIs have rate limits — don't lower the interval.
  If none answers the complication shows `--`.

## See an example (sample face)

![Sample face](docs/images/sample_face.png)

*Mock-up with example values. On the watch the countdowns read e.g. `42m` or `3h 51m`, and the font follows your watch's system font. Left: everything "Ready!"; the gold/iron/crimstone icons show the grey outline version while counting down (see `docs/images/sample_face_alt.png`).*

![Which slot uses which source](docs/images/sample_slots.png)

The repository contains a ready-made sample project, **[`sample/SFLFarmSample.wfs`](sample/SFLFarmSample.wfs)**: a plain dark background,
digital time and date, and exactly **8 complication slots** wired for this app's sources (Wood, Gold, Iron+Crimstone, EUR/USD, FLOWER/USD).
It uses only the placeholder icons from this repo and the system font — no game art, no background image, no custom fonts.

Open it step by step:

1. Install **Samsung Watch Face Studio** (free) and, on your phone and watch, the two APKs from [section 3](#3-install-and-set-up) — the sources must be installed on the watch before you can pick them.
2. In WFS choose **File → Open project** and select `sample/SFLFarmSample.wfs`. You'll see the face as in the picture; the slots show example text such as `Ready!` — that is only the editor preview.
3. Click a complication layer (for example *Wood text*) and look at the right-hand panel: the type is **Short text**, the *default provider* is **Empty**. Nothing else needs to be set in WFS: the real source is chosen on the watch.
4. Optional: change colours/positions, or replace the placeholder images ([docs/CUSTOM_IMAGES.md](docs/CUSTOM_IMAGES.md)). Use **File → Save as** to keep your own copy.
5. Connect your watch (**Test on watch** / *Run on device*) or **Build** and install the face as usual (e.g. with Wear Installer 2 / adb).
6. On the watch: long-press the face → **Customize** → tap each complication → **SFL Farm Watch** → the matching source from the table above (e.g. *Farm Wood (trees)* for both Wood slots, *Farm Iron+Crimstone icons* / *text* for the Iron+Crimstone pair).
7. Open the phone app, enter your API key and farm ID, and press **Save + sync now**. After a few seconds the complications fill with your real data. Tap one to refresh.

> The sample was generated from the structure of a real Watch Face Studio project, but it has not been opened in every WFS version. If WFS shows an error, please open an issue and mention your WFS version.

## 6. Adding the complications in Watch Face Studio

Watch Face Studio can't know our data sources in advance, so you add *empty complication slots* and choose our sources on the watch.

1. In WFS add a **Complication** layer for each thing you want. Suggested slots:
   * **Timer text** (one per resource, or the combined one): complication type **Short text**, show only the *text* element.
     Use a pixel/arcade font if you like (Press Start 2P is a free OFL font, size ~16).
   * **Icon**: complication type **Small image** (not "Icon", which is tinted to one colour). Put the image element in its own slot.
   * **EUR/USD and FLOWER/USD**: **Short text** with the text element (and optionally the *title* element).
2. Set the layer's *default provider* to *Empty* (third-party providers can't be preset) and **turn off "Apply theme colour"**
   on the layers if you want your own text colours.
3. For the combined **Iron+Crimstone text** slot use a short-text layout with **text + title** as two text layers
   (text = iron, title = crimstone) and give each its own colour.
4. Build/install the face (WFS → *Test on watch*, or export and install it as usual).
5. On the watch: long-press the face → **Customize** → select a slot → pick **SFL Farm Watch** → the source
   (e.g. *Farm Wood (trees)*). Repeat for every slot.

**⚠ The 8-complication limit.** WFS allows at most **8 complication slots per watch face**. Icon + text per resource
for four resources already needs 8 slots, before EUR/USD and FLOWER/USD. Tips:
* Use the combined **Iron+Crimstone icons** + **Iron+Crimstone text** pair (2 slots instead of 4).
* Use **one** text slot with a title (text = number, title = label) instead of two slots.
* Drop the icon slots and show text only, or use the `EUR/USD with €/$` source (one text, no title).
* Static pictures that never change don't need a complication slot at all — put them in as normal image layers.

A ready-made sample face is included: see [See an example](#see-an-example-sample-face). It contains no personal layout, background or game art; build your own with the steps above.

## 7. Troubleshooting

| Problem | What to do |
|---|---|
| **Watch face is black right after installing** | Known Wear OS/Samsung face-runtime crash during install. Switch to another face and back. |
| Complications are empty / show `--` or `NO KEY` | Open the phone app, enter key + farm ID, **Save + sync now**; check the status text. Then in *Customize* re-pick the sources (they can't be preset). |
| `KEY? (401/403)` | Key wrong/expired, or the farm doesn't meet the community-API requirements (VIP / level). Regenerate the key in the game. |
| `FARM BLOCKED (403/1010)` | Cloudflare blocks clients with a default/unknown *User-Agent*. The app sends its own (`sfl-watch-fan-project/1.0`); if you modify the code keep a non-default User-Agent. |
| Tapping does nothing | The slot must be a real complication slot (not a plain image). On Samsung watches the first tap may only wake the screen. Make sure both apps are the latest version and the phone is connected. Repeat taps within 60 s only re-send cached data by design. |
| `↻ phone not reachable` | Check the Bluetooth connection / the Wear OS companion app on the phone. Last data stays on the watch and countdowns keep running. |
| Times are off by a few minutes | Open an issue; include the debug text from the phone app (no secrets). |
| Data stops after a while | Disable battery optimisation for the phone app (Android may delay the 15-minute job). |
| Installing an update fails | The new APK must be signed with the same key as the old one — otherwise uninstall first. |

## Project layout

```
mobile/   phone app: API key + farm ID screen, ready-time logic (FarmCalc.kt), network (FarmSync.kt), 15-min job (Phone.kt)
wear/     watch app: complication data sources (FarmSources.kt), tap handler (RefreshActivity.kt), Data Layer listener
tools/    make_placeholders.py — draws the placeholder icons
docs/     CUSTOM_IMAGES.md (own pictures), images/ (README screenshots)
sample/   SFLFarmSample.wfs — example Watch Face Studio project (8 slots, placeholder icons)
```

## Privacy

The app talks only to: `api.sunflower-land.com` (your farm, with your key), `api.kraken.com`, `api.coinbase.com`,
`api.frankfurter.dev` / `api.frankfurter.app` (EUR/USD), `api.coingecko.com`, `sfl.world`, `api.dexscreener.com` (FLOWER price).
No analytics, no servers of ours. Your key and farm ID stay on your phone.

## License

MIT — see [LICENSE](LICENSE). The licence covers this code and the placeholder icons only, not Sunflower Land or its art.
