# Validation — 8 December 2026

Version: `1.3.1-compact-lore-hud`.

- 22 deterministic assertions cover damage math, equipment identity, healing caps,
  native resurrection selection and persistent independent state deadlines.
- Isolated Paper 26.2 build 129 with two real protocol clients exercised all five
  sets, ordinary-item exclusion, damage reductions, sword and bow procs, cancelled
  and partial hits, actual native Player.attack swings, absorption expiry, health
  modifiers, blindness, lifesteal/healing lock and reload without timer reset.
- Native fatal damage tested Blessing, Second Life, independent cooldown return,
  no PlayerDeathEvent on saves, four golden hearts, physical Totem preservation,
  curse blocking ordinary Totems, and actual death when both saves are unavailable.
- Shield alone and armor alone cannot revive; ordinary Totems work outside curse.
- Installed with local/server backups; final live reward/cache verification and
  reload/audit results are recorded below after deployment.
- Browser checks preserve prior crate enchantment/stat reporting and verify new
  ability descriptions, numeric comparison proposals, original values and both
  export modes. Test writes were intercepted; the shared database was untouched.

Gameplay tests isolate the engine on real Paper. They do not claim to reproduce
all combinations of other combat plugins or a populated-server load test. Native
Totem saves avoid the installed dungeons' PlayerDeathEvent life-counting path;
actual dungeon encounters were not run with production players.

## BMS New live verification

- Final 1.3.0 build started successfully; no deprecated attack-event registration.
- 72 templates have crate provenance markers and retain expected item IDs,
  durability, attributes and configured vanilla/AE enchantment presets.
- All 72 actual saved reward items and preview icons match generated tags;
  non-item reward rules remain equal to the pre-deployment backups.
- Plugin verified 72 loaded rewards, delivered stacks and rendered descriptions.
- Audit passed for 5 crates and 77 milestone rewards.
- In-game reload command succeeded; subsequent sync verified 72 rewards with
  zero changed files. Approved live abilities.yml matched the source.
- Delayed AdvancedEnchantments initialization needed one readiness retry; the
  bounded retry completed successfully before final verification.
- Website comparison input and both exports passed browser validation. Existing
  Imperial Protection VI and restored Cursed crate presets still display correctly.

## Compact presentation validation

All prior gameplay scenarios passed again. Added a real-Paper scenario checking
wrapped lore lengths, separate Blessing/Second Life timers, and HUD removal after
equipment removal. Editor input/copy checks passed with no shared-database writes.
Final production pack/reload results are recorded after installation below.

- BMS New loaded 1.3.1 and registered the bmscrate expansion. Supported MythicHUD
  1.3.5 `/hud reload` regenerated its pack successfully (newer docs' `reload all`
  syntax is not supported by this installed version).
- Verified all 72 generated templates against the pre-update backups: gameplay
  settings, enchantments, durability, names/models and attribute semantics match.
  ItemsAdder regenerated modifier IDs on reload; those IDs were normalized for
  comparison, without ignoring modifier values, operations, types or slots.
- 74 ability-badge lore lines use the 25 explicitly registered font glyphs.
- Live ExcellentCrates API verification passed for all 72 loaded rewards and
  previews. Audit passed for 5 crates and 77 milestone rewards.
- An audit requested too early during asynchronous AE initialization failed; the
  bounded readiness retry and final audit both completed successfully afterward.

- Finalized PackSquash output was downloaded and inspected: all 25 ability glyphs
  exist in the packaged font providers, and compiled MythicHUD fonts are present.
  Client rendering was not visually inspected on a production Minecraft client.

## HUD alignment correction

Corrected element and layer alignment to extend rightward; added screen inset and
icon-to-text spacing. Applied using `/hud reload` with no server restart. The
owner-provided Minecraft screenshot confirms readable labels/timers beside icons
without left-edge clipping. Existing ForcePack art and cooldown rules are retained.
