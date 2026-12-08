# BMSCrateMilestones

Version **1.3.1-compact-lore-hud**, updated 8 December 2026 for BMS New.

The plugin tracks crate-opening milestones and gives persistent, once-per-player
collection rewards. Equipment rewards and their ExcellentCrates previews now
refresh from current ItemsAdder definitions instead of retaining old stats.

## How equipment is built

1. `gear.<profile>.item` selects the ItemsAdder item and its original model/ID.
2. Optional `stats-source` copies attributes and maximum durability from another
   ItemsAdder ID, connecting crate weapon models to their main stat definitions.
3. `enchants` and `custom-enchants` apply the configured crate bonuses.
4. With `sync-stats: true`, numeric lore is calculated from the resulting item;
   that same item is saved into the crate reward and preview.

The obsolete `armor-base` override is no longer used. Removing an enchantment or
override from live configuration does not resurrect it from bundled defaults.

## Changing equipment later

- Change ItemsAdder base stats, then run `/iareload`. The ItemsAdder data-loaded
  event schedules automatic synchronization.
- Change crate enchantments in `plugins/BMSCrateMilestones/config.yml`, then run
  `/bmscrateadmin reload`. This reloads configuration and schedules a sync.
- `/bmscrateadmin sync` forces a refresh; `/bmscrateadmin audit` checks milestone
  reward definitions; `/bmscrateadmin export` writes diagnostic item templates.
- `/bmscrateadmin verify` validates the currently loaded ExcellentCrates reward items, preview icons and rendered descriptions against the current equipment builder.
- The equipment website saves team proposals. They still need to be applied to
  server configuration; saving a proposal does not change Minecraft directly.

These are in-game administrator commands and do not restart the backend. Normal
stat/preset configuration edits use reload/sync; replacing Java plugin code/JARs
still requires a restart. Close and reopen an already-open crate/Pity menu after
a refresh so the client receives the new hover text.

Sync runs on startup and item/config reloads, with debouncing. It is not a periodic
player/inventory scan. Only changed files are rewritten. The batch is prepared
before writing, backed up under `sync-backups/`, and written atomically. File IO
runs off the server thread. ExcellentCrates is reloaded directly through its plugin API after changed rewards
are saved, avoiding command alias ambiguity. The loaded rewards are then verified.
Pity Reward tooltips retain item descriptions and append milestone progress. Concurrent edits abort the batch; failed writes restore original files
where safe and produce a console error.

Each reward must survive a serialization/deserialization round trip before the
batch is published. Late dependency initialization receives at most four retries
(5, 15, 30 and 60 seconds); invalid batches never partially replace rewards.

## Current crate rules

- Imperial Drakegoat: **Protection VI** on all four armor pieces. Other configured
  Imperial crate enchantments are retained.
- Cursed Archivist: original vanilla and AdvancedEnchantments presets restored on crate/milestone versions only. Base ItemsAdder definitions remain unenchanted.
- Other sets retain their configured crate enchantments.
- Base damage lore is labeled before enchantment bonuses.

Drop weights, filler rewards, keys, milestone thresholds and player progress are
outside the equipment sync writes. Already-issued player items retain their stats and player-added enchantments.
Recognizable old crate items receive the crate provenance marker on equip; ordinary
ItemsAdder items do not. Renamed old rewards need explicit administrator certification.

## Build

Use JDK 25 to read Minecraft 26.2 APIs; source is compiled with `--release 21`.
Supply Paper 26.2 and its API libraries, ItemsAdder 5.0.0-beta-5, ExcellentCrates
7.2.0, nightcore 2.16.7 and AdvancedEnchantments 9.24.15. Dependency JARs are not
redistributed here.

```powershell
.\build.ps1 -DependencyDirectory 'C:\path\to\dependency-jars'
```

Install the JAR from `artifacts/`, retaining the existing plugin data folder and
progress file. Review configuration and stat-source mappings, back up first, and
restart the backend when replacing the JAR. Keep only one active plugin JAR.

## Archive history

The December 5 archive, old JAR, recovered source and historical patches remain in
`ARCHIVE-MANIFEST.json`, `ARCHIVE-README.md`, `recovered-live-source/`,
`source-history/` and `recovery-scripts/`. They are historical references, not
current compilation inputs. Existing licenses and notices continue to apply.

## Crate set abilities and testing

The five crate sets now have event-driven conditional abilities. These are BMS
set mechanics, not transferable AdvancedEnchantments books. Existing crate AE
and vanilla enchantment presets are retained. Only crate/milestone provenance
items qualify; four matching armor pieces are required for armor abilities.
Tools retain their configured equipment statistics; they gain no invented sword
abilities. Ordinary ItemsAdder copies do not gain these abilities.

Settings: `plugins/BMSCrateMilestones/abilities.yml`. Fractions use `0.20 = 20%`.
Each ability has an `enabled` switch; chances, damage, health, duration and
cooldowns are configurable. Save and run `/bmscrateadmin reload`. This refreshes
rewards/previews too. Reloading does not reset cooldowns. Editing ability rules
never requires a server restart; replacing the Java JAR still does.

```
/bmscrateadmin settings dragonslayer
/bmscrateadmin set sets.dragonslayer.wyrmguard.reduction 0.30
/bmscrateadmin reload
/bmscrateadmin sync
/bmscrateadmin verify
/bmscrateadmin giveset <online-player> dragonslayer
/bmscrateadmin giveset <online-player> dark_lord
/bmscrateadmin giveset <online-player> hero
/bmscrateadmin giveset <online-player> cursed_archivist
/bmscrateadmin giveset <online-player> imperial_drakegoat
/bmscrateadmin give <online-player> dark_lord bow
/bmscrateadmin give <online-player> imperial_drakegoat shield
/bmscrateadmin abilities <online-player>
/bmscrateadmin resetcooldowns <online-player>
```

`giveset` gives four armor pieces and the matching sword; Dark Lord also includes
its bow and Imperial its shield. `give` supports individual configured pieces,
including tools, with tab completion and optional amount (1–36). Free inventory
space is required; commands do not spend keys or award milestone progress.
Permission: `bmscrates.admin`, default OP; LuckPerms `*` satisfies it. No new global
permission grants are needed. Use Survival and disable god mode for combat tests.
For a verified renamed old reward, hold it in the main hand and use
`/bmscrateadmin certify <player> <set> <piece>`; this checks the ItemsAdder ID,
retains its other metadata and is an explicit admin trust operation.

- Dragonslayer: Wyrmguard −30% hostile damage; being hit marks/glows the wearer
  Hunted for 8s with +10% incoming player damage. Sword-only Dragonrend: fully
  charged hits have 20% chance for +20% damage, no cooldown.
- Dark Lord: full set +20% bow damage; matching bow adds 5 percentage points
  (25% total). Below 35% HP: +4 absorption HP for 5s, 35s cooldown. Melee hits
  suppress the armor bow bonus for 4s. Full set takes +10% all-source damage.
  Bow-only Thunderstrike: fully drawn hit has 20% chance for +3 raw lightning
  damage, 6s cooldown; harmless visual, no fire or block damage.
- Hero: full set continuously reduces combat damage 20%; subtle ready particles.
  Matching sword plus full set grants 4 absorption HP for 6s on charged hits,
  10s cooldown, no self stacking. Received combat hits cost +1 chestplate durability.
- Cursed Archivist: full set +8 max HP and heals 25% of actual attributable damage
  dealt (overkill excluded). Lifesteal blocks other healing for 6s, refreshing on
  further healing; own lifesteal remains usable. Full set plus sword: three fully
  charged hits on the same target within 6s add 3 raw damage, 12s cooldown.
  Sword alone refreshes 0.8s blindness on fully charged hits.
- Imperial: full set reduces damage from every source 20%. Below 30% HP grants
  Resistance III + Slowness IV for 15s, 60s cooldown; triggers a 15s ender pearl
  lock. Full set plus sword: charged hits have 15% chance for +20% damage, 8s
  cooldown and harmless flames. Sword alone deals +20% damage below 30% HP.

### Imperial resurrection order

Both abilities require all four matching crate armor pieces AND the matching
Imperial shield held in either hand. Blessing takes priority when ready and uses
native Totem resurrection: 1 HP, four golden hearts, Regeneration II 45s,
Fire Resistance I 40s and Absorption II 5s. If Blessing is cooling, Second Life
can save the player and restore 100% of current maximum HP with the same effects.
Each has its own independent 300s cooldown. Either refreshes a 600s curse blocking
ordinary Totems, while the two custom saves remain eligible. Both cooling or
missing required gear means no custom save. Gear swaps, relogs and restarts do
not clear these timers. Native Totem bypass causes such as `/kill` remain lethal.
These are before-death saves; they produce no PlayerDeathEvent when successful.
No dungeon life counters or dungeon code are modified.

### Performance and persistence

Cached six-slot equipment checks refresh on equipment events. Combat uses cached
loadouts, simple maps and the supported Paper pre-attack event; no per-tick world,
entity or inventory scans. Hero particles use two particles every 40 ticks only
for eligible wearers. Short bookkeeping is bounded and expired entries are pruned.
Normal state snapshots write asynchronously every 5s. Resurrection cooldowns are
synchronously fsynced before granting a save to prevent crash-reset exploits;
that rare operation can incur disk latency. State uses atomic replacement and a
previous copy, and unreadable state fails closed. No zero-lag guarantee is made.
Transient health/absorption modifiers belong to this plugin and are removed safely.
Existing equipped item lore updates when a freshly generated item is obtained;
ability calculations always use current settings.

The equipment editor displays the crate requirements and numeric parameters in
comparison. Parameter boxes save team proposals, with full/changed-only exports
pointing to abilities.yml. Apply approved set-wide proposals to that file or via
`/bmscrateadmin set`; website edits do not silently change the game.

## Compact ability lore and cooldown HUD (1.3.1)

Ability names use compact stitched pixel badges with wrapped descriptions below
(maximum 34 characters per description line by default). The crate-only attribute
summary stays; the duplicate vanilla equipment-attribute block is hidden. Combat
rules, chances, cooldowns, enchantment presets and reward weights are unchanged.

The optional PlaceholderAPI expansion `bmscrate` exposes immutable HUD snapshots.
MythicHUD displays up to six compact icon rows at the upper left, each with a short
name and READY, m:ss or seconds. Blessing and Second Life remain separate; Totem
Seal, Pearl Lock, Healing Lock, Hunted and Broken Focus show their active timers.
Non-cooldown sword abilities show ON or their proc chance rather than a fictitious
recharge. Irrelevant rows disappear when equipment requirements are absent;
active timed penalties remain visible after unequipping, matching their mechanics.

- `abilities.yml`: `presentation.description-width`, `presentation.stitch-names`,
  `presentation.hide-duplicate-attributes` (default true), glyph mappings,
  `hud.enabled` and `hud.update-period-ticks` (default 10, minimum 10).
- `/bmscrateadmin reload` applies lore/HUD switches and synchronizes fresh rewards.
- Position/size: `MythicHUD/layouts/bms_crate_abilities-layout.yml` and
  `MythicHUD/hud_assets/hud/bms_crate_abilities.yml`. Defaults: upper-left origin,
  x +16, y -30, small 18px icon frames; use `/hud reload` after asset changes,
  then `/iazip` to merge the new HUD and ItemsAdder font assets into the client pack.
- Players need the updated server resource pack. Already-issued physical items
  keep their old lore; reopening crates or using the admin give commands obtains
  freshly built compact versions. Stats/enchants of held items are not stripped.

HUD reads never inspect inventories or perform IO: the engine publishes snapshots
twice per second from cached six-slot loadouts, and placeholder requests read a
concurrent immutable map. No added combat task or extra particles are needed.
The bundled server presentation configs require their corresponding font/icon
assets, installed on BMS New. New badge art uses original code-native pixel glyphs
in the supplied Stitch visual style; purchased pack files and rank configurations
are not included in the public source archive.

HUD horizontal alignment: this installed MythicHUD version uses `right` to extend
content rightward from the anchor. Icons start at x +16; labels at x +42, leaving
an 8px gap. Changing horizontal alignment/spacing applies via `/hud reload`; no
new pack download is needed when the existing fonts/textures remain unchanged.
