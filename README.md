# BMSCrateMilestones

Version **1.2.1-crate-preview**, updated 8 December 2026 for BMS New.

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
outside the equipment sync writes. Already-issued player items are not migrated
or stripped of player-added enchantments by this feature.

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
