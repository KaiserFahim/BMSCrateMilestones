# Changes

## 1.3.1-compact-lore-hud — 8 December 2026

- Compact stitched ability-name badges and wrapped second-line descriptions.
- Hide duplicate vanilla attribute tooltip while retaining crate stat summaries.
- Add cached optional PlaceholderAPI cooldown snapshots and upper-left MythicHUD
  rows, with independent resurrection timers and active penalty timers.
- Preserve all 1.3.0 gameplay rules and extend Paper tests for presentation/HUD.

## 1.3.0-crate-abilities — 8 December 2026

- Add approved five-set crate abilities, drawbacks, independent Imperial native
  resurrection cooldowns, persistent Totem curse, and crate provenance checks.
- Add reloadable abilities.yml, safe setting updates/backups, admin give/giveset,
  active-loadout inspection, certification and test-only cooldown reset commands.
- Keep existing crate presets, rewards, progress, base items and dungeon code.
- Use supported Paper pre-attack capture for real fully charged sword swings.
- Add deterministic and real-Paper integration coverage, plus editor ability
  descriptions and editable shared proposals with correct configuration exports.

## 1.2.1-crate-preview — 8 December 2026

- Restore the original Cursed Archivist vanilla and custom enchantments in crate
  and milestone profiles only. Base ItemsAdder items remain unenchanted.
- Reload ExcellentCrates through its plugin API. The old `crates reload` command
  could display command help while leaving live rewards cached.
- Verify the loaded reward stacks, preview icons and rendered item descriptions
  after synchronization, including when saved files have not changed. Stale
  runtime state triggers a reload before verification is repeated.
- Add `/bmscrateadmin verify` for an explicit loaded-reward check.
- Preserve enchantment/stat descriptions in Pity Reward hover text and append
  milestone progress below them.
- Keep Imperial Protection VI and all equipment balance values unchanged.
