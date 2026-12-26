<p align="center">
  <img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guardian-banner.webp" alt="Guardian — server audit log, rollback and inventory recovery" width="1080">
</p>

<p align="center">
  <a href="https://modrinth.com/mod/guardians"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guardian-modrinth.webp" alt="Modrinth" width="126" height="30"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/guardianex"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guardian-curseforge.webp" alt="CurseForge" width="145" height="30"></a>
  <a href="https://github.com/BareMinimumStudios/guardian"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/guardian-source.webp" alt="Source" width="108" height="30"></a>
</p>

<p align="center">
  <a href="https://github.com/BareMinimumStudios/guardian/issues">Issues</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/forks">Forks</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/stargazers">Stars</a> ·
  <a href="https://discord.gg/pcRw79hwey">Discord</a> ·
  <a href="https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md">Command guide</a>
</p>

## Guardian

**Server-side for Fabric and NeoForge.** Find out who emptied a chest, rebuild a griefed roof or recover a player’s inventory without rolling back everyone else’s progress. Players can join with their usual clients.

**What’s new in 0.5.0**

If an inventory restore stalls while Guardian still holds the affected items, staff can [finish the repair online](https://github.com/BareMinimumStudios/guardian/blob/main/docs/ITEM_RECOVERY.md). You can also [send block and item history to MySQL or MariaDB](https://github.com/BareMinimumStudios/guardian/blob/main/docs/EXTERNAL_DATABASES.md) for staff to browse. SQLite keeps the original history and recovery records.

## Set up your server

1. Stop the server and back up the world and the entire `guardian/` directory together.
2. Choose the file for your exact Minecraft version and loader. Put Guardian and its dependencies in the server’s `mods` folder. Remove any older Guardian JAR first.
3. Start the server and run `/guardian status` as an operator. Review `config/guardian/main.toml` and restart after changing settings. Guardian can only show events recorded while the relevant logging was enabled.

**Minecraft versions** include 1.21.1 and 1.21.11 on Java 21, plus 26.1.2, 26.2, 26.3 and 26.4 on Java 25. The 26.3 and 26.4 ports are experimental. Check the [version guide](https://github.com/BareMinimumStudios/guardian/blob/main/docs/VERSION_SUPPORT.md) and the dependencies on your download.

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

Replace `Alex` with a player name. Add `p:2` for the next page. Without a radius, block history covers the current dimension and item history can include other dimensions. [All filters and permissions](https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md)

## Choose the right recovery

| Situation | First step |
| --- | --- |
| A build was damaged | [Preview a block rollback](https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md#block-rollback-and-restore) with `/guardian rollback preview u:Alex t:10m r:5` |
| Items moved between inventories | [Preview transfer rollback](https://github.com/BareMinimumStudios/guardian/blob/main/docs/ONLINE_ITEM_ROLLBACK.md) with `/guardian rollback-items preview u:Alex t:10m r:5` |
| A creative inventory was cleared | [Check recorded deletions](https://github.com/BareMinimumStudios/guardian/blob/main/docs/CREATIVE_ITEM_RECOVERY.md) with `/guardian recover-items preview u:Alex t:10m` |
| A whole inventory needs replacing | [Find a checkpoint](https://github.com/BareMinimumStudios/guardian/blob/main/docs/INVENTORY_BACKUPS.md) with `/guardian inventory list u:Alex` |

Preview before applying. Block redo uses `/guardian restore`. For eligible transfers use [item redo](https://github.com/BareMinimumStudios/guardian/blob/main/docs/ITEM_REDO.md). If a restore was interrupted, follow [recovery instructions](https://github.com/BareMinimumStudios/guardian/blob/main/docs/ITEM_RECOVERY.md) before trying again.

### Example — repair a roof without undoing the whole build

Stand near the damage and run `/guardian lookup r:10`. Check who broke the beams and copy the exact block ID from history. If the log says Alex broke `meadow:pine_wood`, preview just those breaks with `/guardian rollback preview u:Alex t:1h r:10 a:break i:meadow:pine_wood`. Check the skipped changes before proceeding. A logged event can be visible even when the block has since changed and cannot safely be restored.

If the preview covers the right blocks, stay in the same spot and run `/guardian rollback u:Alex t:1h r:10 a:break i:meadow:pine_wood`. This command changes the world. The radius includes height, so check the upper floors if the roof extends beyond ten blocks.

### Example — recover missing items

If a player moved items into a chest, start with `/guardian transactions u:Alex t:10m r:5`. For an eligible transfer, run the rollback preview above. Keep the player online with menus closed and both inventories available. If the preview matches the report, use `/guardian rollback-items apply u:Alex t:10m r:5`, then `/guardian rollback-items confirm <token>` within 30 seconds. Guardian rechecks the slots before moving anything.

## Back up and restore inventories

**Automatic checkpoints are off by default.** Set `automatic = true` under `[inventoryBackups]` and restart to check all online players. Unchanged inventories are skipped. To save a checkpoint now, run `/guardian inventory snapshot u:Alex` while Alex is online with menus closed and the cursor and crafting grid empty.

Checkpoints include the main inventory, armor, offhand, ender chest and supported equipment. Guardian keeps custom names, enchantments and item data. Support for Trinkets, Curios, Accessories, Cosmetic Armor Reworked, Tool Belt, Backpacked and Traveler’s Backpack varies by version.

1. Run `/guardian inventory list u:Alex` and click **View** on a checkpoint from **before** the loss. Omit the name to browse everyone’s checkpoints.
2. Close the viewer and keep Alex online with menus closed. Run `/guardian inventory restore preview <checkpoint UUID>`.
3. If the contents are right, run `/guardian inventory restore apply <checkpoint UUID>` and then `/guardian inventory restore confirm <token>` within 30 seconds.
4. Keep the before-restore checkpoint ID from the completion message. Use it in the same steps to undo the restore.

**A checkpoint replaces the player’s inventory.** Items already moved into a chest stay there and could be duplicated. Prefer a transfer rollback for a known deposit. Keep regular world backups alongside [inventory checkpoints](https://github.com/BareMinimumStudios/guardian/blob/main/docs/INVENTORY_BACKUPS.md).

If a restore stalls, the original administrator can run `/guardian inventory restore reconcile`. If Guardian still controls the affected inventories and reports a partial write, follow the [online repair guide](https://github.com/BareMinimumStudios/guardian/blob/main/docs/ITEM_RECOVERY.md) using the operation ID. After a restart, follow the offline procedure in that guide.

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

Private logging is optional. Disclose it before enabling it and restrict the [permissions](https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md#permissions). Run `/guardian whispers` to search all recorded vanilla whispers or `/guardian spy whispers on` to follow new ones. Use `/guardian spy off` to stop your feed. Command logging and arguments have separate settings.

### Give staff the access they need

- **Investigators** can use `guardian.inspect` and `guardian.lookup` to check blocks and inventory history.
- **Rollback staff** need `guardian.rollback` for block rollback. Reversing item transfers also requires `guardian.rollback.items`.
- **Inventory administrators** need `guardian.inventory` and `guardian.inventory.restore` to replace inventories. Limit these permissions to trusted staff.

See the [permission list](https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md#permissions) for operator levels and separate grants for chat, whispers, commands, exports and maintenance.

## Keep storage under control

SQLite is included and stores history in `guardian/guardian.sqlite` by default. The optional [MySQL or MariaDB report](https://github.com/BareMinimumStudios/guardian/blob/main/docs/EXTERNAL_DATABASES.md) copies block and item history in the background and resumes after connection failures. It excludes private messages and raw inventory data. The copy can lag behind, including after a purge. Keep the local database for recovery.

**Automatic history deletion is off by default.** Run `/guardian database preview`, then `/guardian database health` for stored and eligible counts. Choose retention windows for each category before enabling cleanup. Automatic cleanup pauses under load and leaves protected recovery records alone. See [SQLite maintenance](https://github.com/BareMinimumStudios/guardian/blob/main/docs/MAINTENANCE.md) for settings, manual checks and offline compaction.

## Optional integrations

- [Open Parties and Claims](https://github.com/BareMinimumStudios/guardian/blob/main/docs/STRUCTURE_CLAIMS.md) can protect configured structures from player claims with a 50-block buffer by default.
- [WorldEdit](https://github.com/BareMinimumStudios/guardian/blob/main/worldedit-adapter/README.md) needs a separate adapter for **Fabric 1.21.1 only**.

[Commands and permissions](https://github.com/BareMinimumStudios/guardian/blob/main/docs/COMMANDS.md) · [Inventory recovery](https://github.com/BareMinimumStudios/guardian/blob/main/docs/INVENTORY_BACKUPS.md) · [Maintenance](https://github.com/BareMinimumStudios/guardian/blob/main/docs/MAINTENANCE.md) · [Changelog](https://github.com/BareMinimumStudios/guardian/blob/main/CHANGELOG.md) · [License](https://github.com/BareMinimumStudios/guardian/blob/main/LICENSE)

## Sponsor

<p align="center">
  <a href="https://bisecthosting.com/bareminimum"><img src="https://raw.githubusercontent.com/BareMinimumStudios/guardian/main/docs/assets/bisecthosting.webp" alt="BisectHosting" width="837"></a>
</p>

Use code **`bareminimum`** to get **25% off your first month**!
