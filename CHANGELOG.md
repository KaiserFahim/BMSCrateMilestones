# Changes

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
