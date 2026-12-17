<p align="center">
  <img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guardian-header.webp" alt="Guardian — server audit log, rollback and inventory recovery" width="100%">
</p>

<p align="center">
  <a href="https://modrinth.com/mod/guardians"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/modrinth.webp" alt="Modrinth" height="28"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/guardianex"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/curseforge.webp" alt="CurseForge" height="28"></a>
  <a href="https://github.com/BareMinimumStudios/guardian"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/source.webp" alt="Source" height="28"></a>
</p>

<p align="center">
  <a href="https://github.com/BareMinimumStudios/guardian/issues">Issues</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/forks">Forks</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/stargazers">Stars</a> ·
  <a href="https://discord.gg/pcRw79hwey">Discord</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md">Command guide</a>
</p>

## Who emptied the chest?

Stand beside it, run `/guardian inspect` and right-click. Guardian shows who moved each item, how many they took or added, and when. Use `/guardian inspect ui` to browse the changed slots in a read-only menu.

**Guardian runs on Fabric and NeoForge servers. Players can join without installing it.**

### Investigate a build

Left-click a block in inspection mode to see who changed it. If a whole area was damaged, try `/guardian lookup r:10`. It includes every player and all retained block history within ten blocks. **Filters are optional.** Add `t:1h` for the last hour, or `u:Alex` for one player.

- **Follow items** through supported containers, hoppers, minecarts and modded displays. Search nearby transfers with `/guardian transactions r:10`.
- **Trace world changes** including fire, explosions, fluid movement, growth, decay, pistons and falling blocks. Review sign edits, lectern use, item frames, taming, breeding and deaths.
- **Review player activity** with session history and optional chat, command and vanilla whisper logging. Authorized staff can follow commands and whispers live. Disclose private logging to players before enabling it.
- **Share evidence** with filtered file exports for staff review.

### Recover what was lost

**Damaged build?** Preview a block rollback before applying it. Redo supported changes if you need to reverse the repair.

**Missing items?** Reverse eligible transfers or recover recorded creative deletions. Guardian rechecks inventories before applying changes. Some events are available only for investigation.

**Cleared inventory?** Restore a manual or automatic checkpoint from before the loss. Guardian saves the current inventory first so you can undo the restore. Checkpoints include armor, offhand, ender chest and supported equipment from Trinkets, Curios, Accessories, Cosmetic Armor Reworked, Tool Belt, Backpacked and Traveler’s Backpack. Compatibility varies by version.

### Set up your server

1. Choose your exact Minecraft version and loader. Regular builds cover **1.21.1, 1.21.11, 26.1.2 and 26.2**.
2. Put Guardian and its dependencies in the server’s `mods` folder. Fabric needs Fabric API, Fabric Language Kotlin and Fzzy Config. NeoForge needs Kotlin for Forge and Fzzy Config.
3. Start the server, run `/guardian status` as an operator and choose what to record in `config/guardian/main.toml`. History starts when logging is enabled.

SQLite is included. Use `/guardian database health` to check storage and `/guardian database preview` to review your retention settings. **Automatic history deletion is off by default.**

Optional integrations include [structure claim protection with OPAC](https://github.com/BareMinimumStudios/guardian/blob/main/docs/STRUCTURE_CLAIMS.md) and a [separate WorldEdit adapter for Fabric 1.21.1](https://github.com/BareMinimumStudios/guardian/blob/main/worldedit-adapter/README.md).

[Commands and permissions](https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md) · [Inventory recovery](https://github.com/BareMinimumStudios/guardian/blob/main/docs/INVENTORY_BACKUPS.md) · [Maintenance](https://github.com/BareMinimumStudios/guardian/blob/main/docs/MAINTENANCE.md) · [Changelog](https://github.com/BareMinimumStudios/guardian/blob/main/CHANGELOG.md) · [License](https://github.com/BareMinimumStudios/guardian/blob/main/LICENSE)

## Sponsor

<p align="center">
  <a href="https://bisecthosting.com/bareminimum"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/bisecthosting.webp" alt="BisectHosting" width="837"></a>
</p>

Use code **`bareminimum`** to get **25% off your first month**!
