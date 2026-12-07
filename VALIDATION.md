# Validation — 8 December 2026

Version: `1.2.1-crate-preview`.

- Compiled against the server's Paper, ItemsAdder, ExcellentCrates, nightcore and
  AdvancedEnchantments APIs. The standalone `build.ps1` build reproduced every
  deployed class and resource.
- Installed with local/server backups and restarted BMS New successfully.
- Verified 72 generated equipment templates: item IDs, durability, armor,
  toughness, knockback resistance, melee damage and attack speed.
- Verified 72 actual ExcellentCrates reward stacks and their preview icons against
  the plugin's serialized outputs. The plugin also required a successful item
  serialization round trip before publishing the batch.
- Verified Protection VI on the four Imperial Drakegoat armor pieces. Other
  configured Imperial crate enchantments were retained.
- Verified the restored original vanilla and AdvancedEnchantments presets on all
  15 Cursed Archivist crate/milestone equipment profiles. The base ItemsAdder
  definitions remain unenchanted.
- Compared reward configuration with the backups: weights and other reward
  settings outside item/preview content were unchanged. Milestone mappings were
  unchanged. The integration does not rewrite player progress or crate keys.
- Startup dependency readiness retry completed successfully after the delayed
  AdvancedEnchantments registration.
- `/bmscrateadmin audit` validated 5 crates and 77 milestone reward definitions.
- Verified the actual ExcellentCrates runtime registry: 72 loaded preview icons,
  delivered reward items and rendered descriptions match the equipment builder.
  This includes restored Cursed presets and Imperial armor Protection VI.
- `/bmscrateadmin reload` refreshed and verified all 72 loaded rewards without a
  backend restart, with **0 changed files** on the no-op refresh.
- `/bmscrateadmin verify` passed for all 72 loaded rewards.
- Inspected the Pity menu construction path: it retains item lore and appends
  progress/status lines, instead of replacing enchantment descriptions.
- Public equipment editor check passed: crate Protection VI is separate from
  base-item enchantments, Cursed old crate presets are present, comparison copying includes
  crate values, corrected weapon inputs are present, and no browser errors.

No test rewards were issued to players. Already-issued inventory items were not
migrated. The repository resource configuration and server example were compared
with the active server configuration and match its values. Other unrelated server
startup warnings are outside this validation.
