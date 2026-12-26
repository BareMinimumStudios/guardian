<p align="center">
  <img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guardian-header.webp" alt="Guardian — server audit log, rollback and inventory recovery" width="100%">
</p>

<p align="center">
  <a href="https://modrinth.com/mod/guardians"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/modrinth.webp" width="126" alt="Modrinth" height="30"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/guardianex"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/curseforge.webp" width="145" alt="CurseForge" height="30"></a>
  <a href="https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guide.webp" width="97" alt="Guide" height="30"></a>
  <a href="https://github.com/BareMinimumStudios/guardian"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/source.webp" width="108" alt="Source" height="30"></a>
  <a href="https://discord.com/invite/pcRw79hwey"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/community.webp" width="144" alt="Community" height="30"></a>
</p>

<p align="center">
  <a href="https://github.com/BareMinimumStudios/guardian/issues">Issues</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/forks">Forks</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/stargazers">Stars</a>
</p>

**Someone took the diamonds. Half the roof is gone. The last world backup was six hours ago.**

You could wind the whole server back and lose everyone’s evening of building. With Guardian, you can check the chest, see which blocks changed and preview a repair that leaves the rest of the town alone. Your players can keep playing with their usual clients. Only the server needs Guardian.

### Follow the trail

Turn on `/guardian inspect` and right-click the chest. You’ll see who put items in, who took them out and how many moved. Open `/guardian inspect ui` to compare the slots without touching anyone’s items. If the trail leads to a hopper or a moving chest minecart, check nearby transfers with `/guardian transactions r:10`.

### Put the roof back

Stand under the damage and run `/guardian lookup r:10`. You don’t need a player name or a time to start. Found the culprit? Try `/guardian rollback preview u:Alex t:1h r:10 a:break` to check what would come back. Add an exact block ID like `i:meadow:pine_wood` to restore just the missing beams. Preview leaves the world untouched.

### What else can you investigate?

- **Trace world changes** including fire, explosions, fluid movement, growth, decay, pistons and falling blocks. Review sign edits, lectern use, item frames, taming, breeding and deaths.
- **Review player activity** with session history and optional chat, command and vanilla whisper logging. Authorized staff can follow commands and whispers live. Disclose private logging to players before enabling it.
- **Share evidence** with filtered exports or let staff browse block and item history through an optional [MySQL or MariaDB reporting database](https://github.com/BareMinimumStudios/guardian/blob/main/docs/EXTERNAL_DATABASES.md).

### Recover what was lost

**Interrupted restore?** If Guardian still holds the affected inventories, the original administrator can [finish the repair online](https://github.com/BareMinimumStudios/guardian/blob/main/docs/ITEM_RECOVERY.md). Guardian checks saved and live slots before making changes.

**Damaged build?** Preview a block rollback before applying it. Redo supported changes if you need to reverse the repair.

**Missing items?** Reverse eligible transfers or recover recorded creative deletions. Guardian rechecks inventories before applying changes. Some events are available only for investigation.

**Cleared inventory?** Restore a manual or automatic checkpoint from before the loss. Guardian saves the current inventory first so you can undo the restore. Checkpoints include armor, offhand, ender chest and supported equipment from Trinkets, Curios, Accessories, Cosmetic Armor Reworked, Tool Belt, Backpacked and Traveler’s Backpack. Compatibility varies by version.

### Set up your server

1. Choose your exact Minecraft version and loader. Build targets include **1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4**. The new 26.3 and 26.4 ports are experimental.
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
