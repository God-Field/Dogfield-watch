# Dogfield-watch (WatchField)

A native **Wear OS (Kotlin + Jetpack Compose)** **God Field** client crafted for the **Samsung Galaxy Watch 8 Classic** (`438 × 438` circular AMOLED), featuring an authentic God Field–inspired UI, full rotating-bezel navigation, and live **`godfield.net`** support out of the box (plus custom/local **Dogfield** server switching in Settings).

---

## Game Modes

- **Royal Duel (1v1):** Online matchmaking against live `godfield.net` (or a local Dogfield server) with live countdown rim timer.
- **Hidden Melee (2–9 Players):** Password-protected rooms (`Chant`), Solo or 4 Teams (`▲ / ▼ / ◆ / ●`), host Apocalypse G.F., Shuffle, Lock, and third-party clash playback.
- **Training:** Quick **Bot 1v1** from Home or custom **1–8 Bots** + **Apocalypse G.F.** (`1 / 50 / 75 / 100 / 150 / None`).

---

## Controls (Galaxy Watch 8 Classic)

- **Rotating Bezel (Ring):**
  - **Home:** Scrolls smoothly across the 3 game modes (*Royal Duel*, *Hidden Melee*, *Training*).
  - **Training Setup:** Locked directly to adjusting bot count (`1–8 Bots`).
  - **Battle:** Scrolls across playable cards in your hand strip (and *Pray* when holding no weapons).
  - **Exchange:** Tap **MP** or **`$`** to lock the bezel wheel to scrolling that stat (`±1` against `HP`).
  - **Target Picker:** Always available at 3 o'clock (`‹ 2/2`, `‹ alive/total`, or `‹ You`) to target **yourself**, an **ally**, or **any enemy** (so HP/MP/curse/guardian cards or weapons can target any living player).
- **Split-Screen Touch:**
  - **Bottom half:** Selects/deselects the focused card.
  - **Top half:** Plays staged cards (or *Forgives* / *Prays*).
- **Back Button & Hardware Key Fallback:** Pops staged cards, closes modals/overlays, or prompts to abandon an active match; `KEYCODE_STEM_1`, `KEYCODE_STEM_2`, `KEYCODE_DPAD_CENTER`, and `KEYCODE_ENTER` map to Click.

---

## Screenshots (438 × 438)

| Home | Battle (Attack) | Battle (Defend) |
| :---: | :---: | :---: |
| ![Home](docs/screenshots/home_royal_duel.png) | ![Attack](docs/screenshots/battle_attack.png) | ![Defend](docs/screenshots/battle_defend.png) |

| Exchange | Buy Offer | Target Picker |
| :---: | :---: | :---: |
| ![Exchange](docs/screenshots/exchange_modal.png) | ![Buy](docs/screenshots/trade_modal.png) | ![Target](docs/screenshots/melee_target_picker.png) |

| Training Setup | Hidden Melee Lobby | Third-Party Clash |
| :---: | :---: | :---: |
| ![Training](docs/screenshots/training_setup.png) | ![Lobby](docs/screenshots/hidden_melee_lobby.png) | ![Clash](docs/screenshots/melee_third_party_clash.png) |

---

## Project Structure

- **`:protocol`** — Kotlin JVM module with `GodFieldClient`, `GodFieldNetTransport` (Firebase Anonymous Auth + Cloud Functions + Firestore REST), `DogfieldLocalTransport` (local Dogfield HTTP/SSE), `BattleRules`, `ItemCatalog`, and `WireCodec`.
- **`:app`** — Wear OS Jetpack Compose client (`HomeScreen`, `LobbyScreen`, `MatchmakingScreen`, `BattleScreen`, `BattleModals`, `SettingsScreen`, `WatchFieldViewModel`, `WatchSoundPlayer`).
- **`scripts/import_assets.py`** — Repeatable asset import script for sprites, screens, elements, curses, guardians, audio, and item catalog.

---

## Build, Test & Install

```sh
./gradlew :protocol:test
./gradlew :app:testDebugUnitTest
./gradlew assembleDebug
```

Install onto a Galaxy Watch over Wireless Debugging:

```sh
adb pair <WATCH_IP>:<PAIR_PORT>
adb connect <WATCH_IP>:<DEBUG_PORT>
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Credits

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [docs/LIVE_COMPATIBILITY.md](docs/LIVE_COMPATIBILITY.md).
