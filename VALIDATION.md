# Validation — 8 December 2026

Version: `1.2.0-equipment-sync`.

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
- Verified no preset vanilla or AdvancedEnchantments bonuses on Cursed Archivist
  equipment.
- Compared reward configuration with the backups: weights and other reward
  settings outside item/preview content were unchanged. Milestone mappings were
  unchanged. The integration does not rewrite player progress or crate keys.
- Startup dependency readiness retry completed successfully after the delayed
  AdvancedEnchantments registration.
- `/bmscrateadmin audit` validated 5 crates and 77 milestone reward definitions.
- A subsequent `/iareload` automatically synchronized 72 templates and 72 crate
  rewards with **0 changed files**.
- Public equipment editor check passed: crate Protection VI is separate from
  base-item enchantments, Cursed presets are empty, comparison copying includes
  crate values, corrected weapon inputs are present, and no browser errors.

No test rewards were issued to players. Already-issued inventory items were not
migrated. Other unrelated server startup warnings are outside this validation.
