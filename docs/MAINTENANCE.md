# SQLite maintenance

**Automatic deletion is off by default.** Monitoring can run independently. These settings and commands apply to Guardian's SQLite backend on Fabric and NeoForge. They never delete Minecraft world data, player inventories or checkpoint backups.

## Start with a preview

1. Run `/guardian database preview` as a level 4 operator or with `guardian.database`.
2. Run `/guardian database health` to read the result. If a check is still running, wait for it to finish and run health again.
3. Read each pair as **stored / eligible for deletion**. For example, `chat 820/15` means 820 recorded messages, of which 15 are older than the configured window. `off` means keep that category. The labels `block`, `container`, `entity` and `fluid` correspond to blocks, transactions, entities and fluids. Login and logout share the session window.
4. Back up the entire `guardian/` directory and world together with the server stopped. Check that you can restore them before enabling automatic deletion.

Counts are capped to avoid scanning large tables. `10000+` stored and `1000+` eligible are lower bounds. Preview is a read-only snapshot. Each cleanup selects its own candidates and checks them again. Use [manual purge](COMMANDS.md#delete-old-history) for a one-time confirmed batch.

## Configure retention

Edit the existing sections in `config/guardian/main.toml` and restart. Keep `enabled = false` while tuning the preview. Set it to `true` only when ready for permanent, recurring deletion without a confirmation prompt.

```toml
[maintenance]
enabled = false
intervalHours = 24
batchSize = 1000
maxBatches = 10
pauseBetweenBatchesMs = 500
pauseWhenServerLagging = true
monitoring = true
warningGiB = 50

[maintenance.retention]
blocks = 90
transactions = 60
chat = 30
whispers = 30
commands = 30
sessions = 30
entities = 30
fluids = 30
```

- Ages are in days. **Zero keeps that category indefinitely.** Deletion covers every player and world. A shorter window can remove evidence you need for rollback or redo.
- The first cleanup can start five minutes after startup. The interval runs from completion and resets on restart. Defaults cap each run at 10,000 records across all categories. A backlog can take several runs to clear.
- A low-priority worker selects expired rows on a separate read connection. It attempts up to 16 rows per transaction, yields for at least 100 ms between slices and observes the configured pause between batches. Busy storage, queued writes and recovery work defer cleanup. By default a tick over 75 ms pauses work for five seconds. Storage speed still affects performance.
- A retained item rollback journal can put **all block and transaction history** on hold. Pending block changes protect their positions. Guardian never deletes recovery journals through retention. Checkpoints follow [their own limits](INVENTORY_BACKUPS.md#automatic-backups).
- The size warning counts the database and its write-ahead log. Set `warningGiB = 0` to disable warnings. It never overrides retention. Deleted space can be reused without reducing the file size.

## Health and checks

Use `/guardian database health` for cached status, the latest preview and the number deleted since startup. Run preview again to refresh remaining counts. The monitor checks metadata and samples up to 32 recent records from one rotating category after a minute, then every 15 minutes. It cannot certify every page.

| Command | Purpose |
| --- | --- |
| `/guardian database check` | Check metadata |
| `/guardian database check inventory` | Check checkpoint, journal and recovery tables |
| `/guardian database check blocks` | Check block history |
| `/guardian database check items` | Check item history and related tables |
| `/guardian database check activity` | Check chat, whispers, commands and sessions |
| `/guardian database check entities` or `fluids` | Check the chosen history |
| `/guardian database check full` | Request SQLite's database-wide quick check on a background reader |
| `/guardian database cancel` | Request cancellation and defer automatic cleanup by one interval |

Only one maintenance job runs at a time. Cancellation cannot reverse committed deletions. Run large checks during quiet hours. A scan can be interrupted by load or write-ahead log growth. For a dedicated startup scan see [manual verification](ITEM_RECOVERY.md#sqlite-startup-after-a-crash).

Guardian reports SQLite corruption, format, disk-full and I/O errors separately from a busy database. A detected storage fault suspends automatic deletion. Preserve the files, investigate the server log and verify a backup before restarting. A successful sample does not rule out corruption elsewhere.

## Reclaim disk space manually

Compaction is optional and requires downtime. Never use it as a corruption repair.

1. Stop the dedicated server. Back up the world and the full `guardian/` folder. Resolve any pending inventory recovery first.
2. Check that free space on the database volume exceeds **twice the database file size**. Allow additional headroom for other server files.
3. Add `-Dguardian.sqliteCompact=confirm` to the JVM startup arguments for one start. Remove any item-recovery argument first.
4. Start once. Guardian runs SQLite VACUUM and a full quick check before exiting. Do not interrupt it. Wait for **Guardian compaction complete** in the console. A hosting panel may label the intentional exit as a crash.
5. Remove the argument before starting normally. If verification fails, keep the backup and investigate before allowing players to join.
