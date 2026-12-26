<p align="center">
  <img src="docs/assets/guardian-header.webp" alt="Guardian — server audit log, rollback and inventory recovery" width="100%">
</p>

<p align="center">
  <a href="https://modrinth.com/mod/guardians"><img src="docs/assets/modrinth.webp" width="126" alt="Modrinth" height="30"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/guardianex"><img src="docs/assets/curseforge.webp" width="145" alt="CurseForge" height="30"></a>
  <a href="https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md"><img src="docs/assets/guide.webp" width="97" alt="Guide" height="30"></a>
  <a href="https://github.com/BareMinimumStudios/guardian"><img src="docs/assets/source.webp" width="108" alt="Source" height="30"></a>
  <a href="https://discord.com/invite/pcRw79hwey"><img src="docs/assets/community.webp" width="144" alt="Community" height="30"></a>
</p>

<p align="center">
  <a href="https://github.com/BareMinimumStudios/guardian/issues">Issues</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/forks">Forks</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/stargazers">Stars</a>
</p>

# Guardian 0.5.0

**Someone took the diamonds. Half the roof is gone. The last world backup was six hours ago.**

You could wind the whole server back and lose everyone’s evening of building. With Guardian, you can check the chest, see which blocks changed and preview a repair that leaves the rest of the town alone. Your players can keep playing with their usual clients. Only the server needs Guardian.

### Follow the trail

Turn on `/guardian inspect` and right-click the chest. You’ll see who put items in, who took them out and how many moved. Open `/guardian inspect ui` to compare the slots without touching anyone’s items. If the trail leads to a hopper or a moving chest minecart, check nearby transfers with `/guardian transactions r:10`.

### Put the roof back

Stand under the damage and run `/guardian lookup r:10`. You don’t need a player name or a time to start. Found the culprit? Try `/guardian rollback preview u:Alex t:1h r:10 a:break` to check what would come back. Add an exact block ID like `i:meadow:pine_wood` to restore just the missing beams. Preview leaves the world untouched.

The build menu covers **1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4**. The new 26.3 and 26.4 ports are experimental. Other ports from 1.21.4 through 1.21.10 are manual builds. Use Java 21 for 1.21.x and Java 25 for 26.x. Check [version support](docs/VERSION_SUPPORT.md) for port testing status.

## Install

1. Stop your server. Back up the world and the complete `guardian/` directory together.
2. Replace the old Guardian jar in `mods/` with the file for your exact Minecraft version and loader. Install the dependencies listed on that download.
3. Start the server and run `/guardian status` as an operator. SQLite is bundled. For panel access, enable the optional [MySQL or MariaDB reporting copy](docs/EXTERNAL_DATABASES.md). SQLite remains the source for recovery. The default database is `guardian/guardian.sqlite`.

| Minecraft 1.21.1 | Server dependencies |
| --- | --- |
| Fabric | Loader 0.19.5+, Fabric API 0.116.17+, Fabric Language Kotlin 1.14.1+ and Fzzy Config 0.7.6+ |
| NeoForge | NeoForge 21.1.256+, Kotlin for Forge 5.12+ and Fzzy Config 0.7.6+ |

## Investigate a report

Run `/guardian inspect`. **Left-click a block** for its history or **right-click a container** to see deposits and withdrawals. Click a chest or hopper minecart to follow its history after it moves. Try `/guardian inspect ui` for a read-only slot viewer. Run `/guardian inspect` again to exit.

**History filters are optional.** Search without a name or time to include everyone and all retained dates. Each command searches its own category. Use `/co` as a shortcut for `/guardian`.

| Question | Try this |
| --- | --- |
| What changed around me? | `/guardian lookup r:10` |
| Who moved items nearby? | `/guardian transactions r:10` |
| Where did the coal go? | `/guardian transactions i:minecraft:coal r:5 t:1h` |
| Who edited this sign? | `/guardian lookup c:sign r:5` |
| What happened to an item frame? | `/guardian entities a:frame r:10` |
| Who used a bucket? | `/guardian fluids u:Alex t:1h` |
| Who logged in today? | `/guardian sessions t:1d` |
| How do I save evidence? | `/guardian export blocks r:10 t:1h l:100` |

Replace `Alex` with a player name. Add `p:2` for the next page. Without a radius, block history covers the current dimension and item history can include other dimensions. [All filters and permissions](docs/COMMANDS.md)

## Choose the right recovery

| Situation | First step |
| --- | --- |
| A build was damaged | [Preview a block rollback](docs/COMMANDS.md#block-rollback-and-restore) with `/guardian rollback preview u:Alex t:10m r:5` |
| Items moved between inventories | [Preview transfer rollback](docs/ONLINE_ITEM_ROLLBACK.md) with `/guardian rollback-items preview u:Alex t:10m r:5` |
| A creative inventory was cleared | [Check recorded deletions](docs/CREATIVE_ITEM_RECOVERY.md) with `/guardian recover-items preview u:Alex t:10m` |
| A whole inventory needs replacing | [Find a checkpoint](docs/INVENTORY_BACKUPS.md) with `/guardian inventory list u:Alex` |

Preview before applying. Block redo uses `/guardian restore`. For eligible transfers use [item redo](docs/ITEM_REDO.md). If a restore was interrupted, follow [recovery instructions](docs/ITEM_RECOVERY.md) before trying again.

### Inventory backups

Run `/guardian inventory snapshot u:Alex` while Alex is online. To capture online players automatically, enable `inventoryBackups.automatic` in the server config and restart. Choose a checkpoint from **before** the loss. Restoring saves an undo checkpoint but can duplicate items moved elsewhere. Limit restore permissions to trusted staff.

Checkpoints include armor, offhand, ender chest and [supported modded equipment](docs/INVENTORY_BACKUPS.md). They do not replace a world backup.

## Choose what to log

Player block changes, supported item transactions and login/logout events are enabled by default.
Other categories are optional. Edit Guardian's generated server configuration under `config/guardian`
and restart the server.

| What to record | Setting |
| --- | --- |
| Hopper transfers, including minecarts | `logging.automatedContainerTransfers` |
| Sign text and appearance, including supported plaques | `logging.signTextChanges` |
| Lectern books, opening and page turns | `logging.lecternInteractions` |
| Public chat | `activity.chat` |
| Player commands | `activity.commands` |
| Vanilla `/msg`, `/tell` and `/w` | `activity.whispers` |
| Staff live spy (also needs the matching logging switch) | `activity.liveSpy` |
| Entity deaths, names, taming, breeding or item frames | The matching switch under `entities` |
| Bucket changes or natural fluid flow | The matching switch under `fluids` |
| Fire, explosions, growth, decay, pistons or falling blocks | The matching switch under `environment` |

Copper waxing and axe scraping use the default player block logging.
Lectern book insertion/removal also appears in item transactions.
Optional environmental, entity, sign and lectern history is for investigation only.

Modded blocks and items are recorded when they use supported interaction and inventory paths.
Custom storage and menus may need compatibility work.

### Staff activity

Private logging is optional. Disclose it before enabling it and restrict the [permissions](docs/COMMANDS.md#permissions). Run `/guardian whispers` to search all recorded vanilla whispers or `/guardian spy whispers on` to follow new ones. Use `/guardian spy off` to stop your feed. Command logging and arguments have separate settings.

## Keep storage under control

**Automatic history deletion is off by default.** Run `/guardian database preview`, then `/guardian database health` for stored and eligible counts. Choose retention windows for each category before enabling cleanup. Automatic cleanup pauses under load and leaves protected recovery records alone. See [SQLite maintenance](docs/MAINTENANCE.md) for settings, manual checks and offline compaction.

## Optional integrations

- [Open Parties and Claims](docs/STRUCTURE_CLAIMS.md) can protect configured structures from player claims with a 50-block buffer by default.
- [WorldEdit](worldedit-adapter/README.md) needs a separate adapter for **Fabric 1.21.1 only**.

## Project links

[Shared Modrinth and CurseForge description](docs/COPY-PASTE.md) · [Changelog](CHANGELOG.md) · [Development](DEVELOPMENT.md) · [License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)

## Sponsor

<p align="center">
  <a href="https://bisecthosting.com/bareminimum"><img src="docs/assets/bisecthosting.webp" alt="BisectHosting" width="837"></a>
</p>

Use code **`bareminimum`** to get **25% off your first month**!
