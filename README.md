# TikTok Simple Interaction

A vanilla-friendly **TikTok Live stream companion mod** for **Minecraft Fabric `26.3`** (Java `25`), powered by [`TikTokLiveJava`](https://github.com/jwdeveloper/TikTokLiveJava) (`1.13.1-Release`).

Instead of adding combat gimmicks or breaking survival gameplay, this mod brings real-time TikTok Live information into Minecraft naturally—through chat, the `TAB` list, custom Inventory UI, auto-signed books, and peaceful villager interactions—so you can stay immersed in-game without alt-tabbing.

Every single feature includes a dedicated **offline `/tiktok trigger` command** so you can develop and test everything without going live.

---

## Requirements & Tech Stack

- **Minecraft:** `26.3`
- **Java:** JDK `25` (e.g., Eclipse Temurin 25)
- **Fabric Loader:** `0.20.1`
- **Fabric API:** `0.169.0+26.3`
- **Fabric Loom:** `1.19.7` (Gradle `9.8.2` via wrapper)
- **Libraries (bundled via Fabric Jar-in-Jar — standalone `.jar` ready for Minecraft Launcher):**
  - `com.github.jwdeveloper.TikTok-Live-Java:Client:1.13.1-Release` (via JitPack)
  - `com.twelvemonkeys.imageio:imageio-webp:3.15.3` (pure-Java `.webp` decoder for TikTok CDN gift icons)

---

## Quick Start (Development)

```powershell
# Point to JDK 25 if JAVA_HOME is not set globally
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot"

# Launch Minecraft 26.3 dev client with the mod loaded
.\gradlew.bat runClient

# Build the mod jar (output in build/libs/)
.\gradlew.bat build
```

---

## Features

### 1. Live TikTok Chat & Stream Shares (`.onComment`, `.onShare`)
- Relays TikTok viewer chat directly into Minecraft chat styled like normal player messages:
  - `<[TT] Username> Hello!`
  - `<[TT Share] Username> shared the stream!`
- Hovering over the `[TT]` or `[TT Share]` badge displays the viewer's `@handle`, current `#Rank`, and `Points`.
- Automatically awards viewer points in `TAB` (`+5` per comment, `+10` per share).

### 2. Stream Viewers, Rank & Points in `TAB` (`.onJoin`, `.onLike`, `.onRoomInfo`)
- Displays active TikTok viewers directly inside Minecraft's **`TAB`** list sorted cleanly by points right below real players:
  - `[#1] Nina (420 pts)` *(Gold)*
  - `[#2] BudiGG (260 pts)` *(Aqua)*
  - `[#3] SaraMC (150 pts)` *(Light Purple)*
- Custom `TAB` header and footer show live connection status (`@username [LIVE]` or `[OFFLINE TEST]`), live stream viewer count, and total tracked viewers.
- *Note:* TikTok's WebCast API reports the total live viewer count plus individual viewers when they join, comment, like, share, follow, or gift (it does not list silent pre-existing lurkers).

### 3. Follow Big-Screen Title Alert (`.onFollow`)
- Displays a centered Minecraft **Title + Subtitle** (`New Follower!` / `@username just followed you!`) with a gentle chime and awards `+15` viewer points in `TAB`.

### 4. Deduplicated Gift Combos & Wandering Trader Drops (`.onGiftCombo`)
- Uses **`.onGiftCombo`** exclusively so gifts are never double-triggered:
  - While a viewer is tapping a streak (`Begin` / `Active`), shows a live counter above your hotbar (`[Combo] @alice sending Rose x5...`).
  - Once the streak ends (`Finished` — also emitted for single non-combo gifts), spawns **one** invulnerable **Wandering Trader** near the player holding the custom **`tiktok_simple_interaction:tiktok_gift`** item named `@username gifts`.
  - The Wandering Trader faces you, drops the glowing gift item toward you, leaps high into the sky with firework/cloud/end-rod particles, and despawns at the apex.

### 5. Dynamic `.webp`/`.png` Gift Icon Fetching & Local Cache
- Downloads gift icons directly from TikTok API URLs (including `~tplv-obj.webp` images from TikTok CDN / `streamtoearn.io/gifts`) asynchronously on a background thread.
- Decodes `.webp`/`.png`/`.jpg` into normalized `64x64` PNGs and caches them locally by `giftId` under:
  - `config/tiktok_simple_interaction/gifts/<giftId>.png`
  - `config/tiktok_simple_interaction/gifts/catalog.json`
- **Cache-first:** Whenever another viewer sends the same `giftId`, the icon is loaded straight from local storage without downloading or recreating it again.

### 6. Custom Inventory Side Panel HUD (Coin Jar + Scrollable 4x4 Gift Vault)
- Opening your Inventory (`E`) displays a classic Minecraft-styled panel attached to the right side:
  - **Top — Pixel-Art Glass Coin Jar:** Dynamically fills with glowing gold coins from bottom to top as you collect dropped gifts.
  - **Middle — Green Progress Bar:** Tracks progress toward your configurable coin goal (hover for exact coins and percentage).
  - **Bottom — Scrollable 4x4 Gift Vault:**
    - When you pick up a dropped `@username gifts` item from the Wandering Trader, its **coins go into the Coin Jar** and the **gift piles up in the 4x4 vault** (`@username gifts` x1, x2, x10...) displaying the locally cached TikTok gift image.
    - Supports **mouse wheel scrolling** and a **clickable/draggable vertical scrollbar** so unlimited viewer gifts scroll smoothly.
    - Hovering any slot shows `@username gifts`, gift name, piled amount, total coins, and `giftId`.
- Vault state persists across restarts in `config/tiktok_simple_interaction/vault.json`.

### 7. Jar-Full Reset, Villager Thank-You Parade & Auto-Signed Gift Book
When the Coin Jar reaches its target (`totalCoins >= coinGoal`):
1. The current gift cycle is snapshotted, and the **Coin Jar resets to `0` and all 4x4 vault slots clear**.
2. **One-by-One Villager Parade:**
   - Spawns a friendly, invulnerable Villager **one by one** for each viewer who gifted during that cycle.
   - Displays `@username` floating above the villager's head.
   - Shows dialogue above your hotbar: `@username: "Hey, I've given you Rose 5x, Galaxy 2x!"`
   - Each villager **actively follows you** (and catches up across distance or dimensions) until their turn finishes, then vanishes before the next gifter arrives.
3. **Final Wandering Trader & Auto-Signed Stream Gift Book:**
   - After the last viewer villager finishes, a final Wandering Trader spawns holding an **auto-signed Written Book**, delivers it to you, leaps into the sky, and despawns.
   - **Title:** Stream date (e.g., `6 December 2026`).
   - **Pages** (auto-paginated):
     ```text
     6 December 2026 stream

     - @alice gifting Rose 5x
     - @alice gifting Galaxy 2x
     - @bob gifting Finger Heart 4x
     ```

### 8. Pinned Comments & Viewer Questions via Librarian Villager (`.onRoomPin`, `.onQuestion`)
- Spawns an invulnerable **Librarian Villager** (`[Pinned] @username` or `[Q&A] @username`) holding an **auto-signed Written Book** containing the full pinned message or viewer question.
- Follows you briefly while showing a preview above the hotbar, drops the glowing signed book, and despawns in enchantment particles.

### 9. Treasure Chest Event via Descending Wandering Trader (`.onChest`)
- A glowing **Wandering Trader** descends from above right in front of you surrounded by a **golden-yellow particle aura**.
- Places a temporary **Chest** block in front of you (only in air, never overwriting your builds) and announces in chat & above your hotbar who dropped the chest and how many coins are inside.
- After announcing, removes the temporary chest cleanly, carries it back up into the sky with a golden trail, and despawns with it.

### 10. Death, Respawn & Orphan Cleanup Safety
- Every temporary mod Villager and Wandering Trader is tagged with `tiktok_temp_npc`.
- If the player dies during a parade, active villagers despawn immediately so none linger at the death spot, and the parade cleanly resumes right next to you after respawning.
- Any orphaned `tiktok_temp_npc` reloaded from disk on chunk load is automatically discarded, and temporary Treasure Chest blocks are always restored to air on completion, death, or server stop.

---

## Command Reference

### Live Connection & Utility Commands *(requires OP / Gamemaster level)*
| Command | Description |
| :--- | :--- |
| `/tiktok connect <tt_username>` | Connect to a live TikTok stream (saves username in `config.json`) |
| `/tiktok reconnect` | Reconnect to the last saved TikTok username |
| `/tiktok disconnect` | Disconnect from the active TikTok stream |
| `/tiktok status` | Show live connection state, viewer counts, Jar progress, HUD & auto-reconnect state |
| `/tiktok apikey <key>` | Save an optional EulerStream API key persistently to `config.json` |
| `/tiktok book` | Print an auto-signed Stream Gift Book of your current Coin Jar cycle anytime |
| `/tiktok hud toggle` | Toggle the minimal top-left Live Status HUD overlay (saved in `config.json`) |
| `/tiktok config autoreconnect <true\|false>` | Enable or disable auto-reconnect on disconnect (saved in `config.json`) |
| `/tiktok cleanup` | Remove any leftover mod villager/trader entities within 128 blocks |

### Vault & Coin Jar Commands
| Command | Description |
| :--- | :--- |
| `/tiktok vault goal <coins>` | Set the Coin Jar target (default: `1000`) |
| `/tiktok vault addcoins <amount>` | Add coins directly to the Coin Jar (triggers Jar-Full if goal reached) |
| `/tiktok vault clear` | Reset the Coin Jar and clear all 4x4 Gift Vault slots |
| `/tiktok vault cache` | Show how many `giftId`s are cached locally and the cache directory path |

### Offline Trigger Commands (Test Everything Offline)
| Command | Feature Tested |
| :--- | :--- |
| `/tiktok trigger chat <username> <message>` | TikTok chat relay + `TAB` points |
| `/tiktok trigger share <username>` | Stream share message in chat + `TAB` points |
| `/tiktok trigger follow <username>` | Big-screen Title + Subtitle follower alert (queued) |
| `/tiktok trigger follow_burst <count>` | Queue multiple rapid followers to verify non-overlapping Title playback |
| `/tiktok trigger role <username> <host\|mod\|sub\|none>` | Assign `[HOST]` / `[MOD]` / `[SUB]` role badge to a viewer in chat & `TAB` |
| `/tiktok trigger live_ended` | Simulate `.onLiveEnded` automatic signed Stream Gift Book delivery |
| `/tiktok trigger viewer join <username> [points]` | Add a viewer to the `TAB` list |
| `/tiktok trigger viewer points <username> <amount>` | Update a viewer's points and re-sort `TAB` ranks |
| `/tiktok trigger viewer leave <username>` | Remove a viewer from `TAB` |
| `/tiktok trigger viewer count <count>` | Set simulated live viewer count in `TAB` footer |
| `/tiktok trigger viewer demo` | Populate 5 ranked demo viewers in `TAB` |
| `/tiktok trigger viewer clear` | Clear all tracked viewers from `TAB` |
| `/tiktok trigger gift <username> <gift_name> [item] [count]` | Spawn Wandering Trader gift drop (custom item or vanilla override) |
| `/tiktok trigger gift_sample <username> [count] [coins]` | Quick test with TikTok CDN Rose `.webp` URL (`giftId=5655`) |
| `/tiktok trigger gift_url <user> <gift_id> <name> <coins> <count> <url>` | Fetch, decode, locally cache, and drop any browser `.webp`/`.png` gift URL |
| `/tiktok trigger gift_combo <username> <gift_name> <count> [coins]` | Simulate live combo streak (`x1..xN`) ending in one deduplicated drop |
| `/tiktok trigger vault_demo` | Fill 24 viewer gift stacks (`700/1000` coins) to test scrolling in Inventory (`E`) |
| `/tiktok trigger jar_full` | Trigger Jar-Full reset -> Villager Parade -> Auto-Signed Stream Gift Book |
| `/tiktok trigger pin <username> <message>` | Spawn Librarian Villager delivering an auto-signed Pinned Comment book |
| `/tiktok trigger question <username> <question>` | Spawn Librarian Villager delivering an auto-signed Q&A Question book |
| `/tiktok trigger chest <username> <coins>` | Spawn descending Wandering Trader with yellow aura & temporary Treasure Chest |

---

## Local Storage Layout

All runtime data is stored under `<gameDir>/config/tiktok_simple_interaction/`:

```text
config/tiktok_simple_interaction/
├── config.json             # Saved API key, last username, auto-reconnect, HUD toggle & point values
├── viewers.json            # Persisted viewer leaderboard (points & role badges across restarts)
├── vault.json              # Persisted Coin Jar total, goal, and piled-up gift vault slots
└── gifts/
    ├── catalog.json        # Cached metadata mapped by giftId
    └── <giftId>.png        # Locally cached 64x64 RGBA PNG icons (decoded from WebP/PNG/JPG)
```

---

## Project Structure

```text
src/
├── main/java/com/tiktoksimpleinteraction/
│   ├── TikTokSimpleInteraction.java      # Mod entrypoint, lifecycle & orphan entity cleanup
│   ├── chat/TikTokChatRelay.java         # Chat & share message formatting
│   ├── command/TikTokCommands.java       # /tiktok live, vault, cleanup, and offline trigger commands
│   ├── gift/
│   │   ├── ChestEventManager.java        # .onChest descending trader, yellow aura & temp chest
│   │   ├── GiftCelebrationManager.java   # Jar-Full Villager parade & final signed book trader
│   │   ├── GiftItemMapper.java           # Default placeholder gift item mappings
│   │   ├── GiftLocalStorage.java         # Local giftId image cache & WebP-to-PNG downloader
│   │   ├── LibrarianBookManager.java     # .onRoomPin & .onQuestion Librarian book delivery
│   │   ├── StreamGiftBookBuilder.java    # Auto-signed Written Book builder (date & notes)
│   │   └── WanderingGiftManager.java     # Wandering Trader spawn -> drop -> jump -> despawn
│   ├── interaction/InteractionHandler.java # Shared handler for live events & offline triggers
│   ├── item/
│   │   ├── ModItems.java                 # Registers tiktok_simple_interaction:tiktok_gift
│   │   └── TikTokGiftItem.java           # Custom gift item metadata ("@username gifts")
│   ├── mixin/
│   │   ├── ClientboundPlayerInfoUpdatePacketAccessor.java # Fake viewer entries in TAB list
│   │   └── ItemEntityPickupMixin.java    # Routes picked-up gift items into Coin Jar & Vault
│   ├── network/VaultSyncPayload.java     # S2C Fabric payload syncing Coin Jar & Vault slots
│   ├── tiktok/TikTokService.java         # Live TikTokLiveJava client & event subscriptions
│   ├── vault/
│   │   ├── GiftVaultEntry.java           # Piled-up gift entry model
│   │   └── GiftVaultManager.java         # Jar coins, goal, persistence & Jar-Full trigger
│   └── viewer/
│       ├── ViewerData.java               # Viewer handle, deterministic TAB UUID & points
│       └── ViewerTabManager.java         # Ranked TAB list & header/footer sync
└── client/java/com/tiktoksimpleinteraction/client/
    ├── TikTokSimpleInteractionClient.java # Client networking receiver
    ├── gift/GiftTextureCache.java        # Loads local cached PNGs into DynamicTexture
    ├── mixin/
    │   ├── AbstractContainerScreenMixin.java # Panel click safety, wheel scroll & drag
    │   └── InventoryScreenMixin.java     # Renders side panel on InventoryScreen
    ├── ui/GiftVaultPanelRenderer.java    # Coin Jar, green bar, scrollable 4x4 slots & tooltips
    └── vault/ClientVaultState.java       # Client-side mirror of Coin Jar & Vault entries
```

---

## Active `TikTokLiveJava` Hooks

| Hook | Behavior in Mod |
| :--- | :--- |
| `.onConnected` / `.onDisconnected` / `.onError` | Connection status notices & `TAB` `[LIVE]` indicator |
| `.onComment` | Relays TikTok chat to Minecraft chat + awards `TAB` points |
| `.onShare` | Relays stream shares to Minecraft chat + awards `TAB` points |
| `.onFollow` | Big centered Title + Subtitle alert + chime + `TAB` points |
| `.onJoin` / `.onLike` / `.onRoomInfo` | Tracks viewers, points, ranks, and live viewer count in `TAB` |
| `.onGiftCombo` | Live combo action-bar preview; single Wandering Trader drop on `Finished` |
| `.onEvent(TikTokRoomPinEvent.class, ...)` | Librarian Villager delivers auto-signed Pinned Comment book |
| `.onQuestion` | Librarian Villager delivers auto-signed Viewer Question book |
| `.onEvent(TikTokChestEvent.class, ...)` | Descending Wandering Trader with yellow aura & temporary Chest |

---

## License

This project is licensed under **CC0-1.0** — see [LICENSE](LICENSE) for details.
