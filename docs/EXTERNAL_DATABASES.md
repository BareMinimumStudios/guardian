# View Guardian history in MySQL or MariaDB

Guardian 0.5.0 can send block and item history to a **dedicated reporting database**. Staff can browse the copy through a hosting panel while SQLite continues recording gameplay locally. This is optional and disabled by default. It does not reduce local disk usage.

## Set it up

1. Create a separate, empty MySQL or MariaDB database for **one** Guardian server. Use InnoDB. Give Guardian a dedicated account with CREATE, SELECT, INSERT and DELETE on that database. Give panel viewers SELECT only. Restrict network access to the server.
2. Install the official [MariaDB Connector/J 3.x](https://mariadb.com/docs/connectors/mariadb-connector-j) JAR in a private folder outside `mods`. The driver runs as server code, so verify the download and restrict write access. Use a server certificate trusted by Java and a matching DNS name. Guardian requires [certificate and hostname verification](https://mariadb.com/resources/blog/whats-new-in-mariadb-connector-j-3-0/).
3. Set the following **environment variables** on the Minecraft process. Use the host's secret settings for the password. If your panel cannot set these variables, ask your host before enabling reporting. Never put the password in a public startup command.
4. Restart Minecraft. Run `/guardian database health` and check for a connected report. The block and item gaps estimate how far the newest copied source IDs trail SQLite. Gaps include skipped IDs and do not measure pending purge or rollback changes.

| Variable | Example or default |
| --- | --- |
| GUARDIAN_REPORT_ENABLED | `true` to enable |
| GUARDIAN_REPORT_DRIVER | `/home/container/private/mariadb-java-client.jar` |
| GUARDIAN_REPORT_HOST | `db.example.org` |
| GUARDIAN_REPORT_PORT | `3306` |
| GUARDIAN_REPORT_DATABASE | `guardian_report` |
| GUARDIAN_REPORT_USER | `guardian_writer` |
| GUARDIAN_REPORT_PASSWORD | Set privately |
| GUARDIAN_REPORT_BATCH | 16 new events per stream per pass, range 1–64 |

## Read the report

```sql
SELECT event_ms, actor_name, action_name, world_name, x, y, z,
       before_id, before_count, after_id, after_count, rollback_state
FROM guardian_history
WHERE stream = 'BLOCK'
ORDER BY source_id DESC LIMIT 50;
```

Use `ITEM` for item changes. One transaction can touch several slots. Group them by `event_uuid`. Counts show each slot before and after. A player slot has no block coordinates. Item status describes the transaction's journal claim. Times are Unix milliseconds. The report includes names and UUIDs. It excludes raw item data, checkpoint contents, chat, commands and whispers.

## Outages and retention

A single background worker reads SQLite in bounded batches. It saves each cursor and its rows in one transaction. On disconnect it retries with increasing waits up to one minute and reads the committed cursor again. Only one reporting writer can hold the database lock. A missing driver or invalid configuration requires a restart after correction.

A rolling comparison revisits old rows, refreshes rollback status and removes purged rows. **Deletion is delayed** and large histories can take a long time to revisit. Check `guardian_progress.checked_ms` for the last pass and `sweep_ms` for the last completed sweep (zero until the first finishes). Stopping reporting leaves the copy in place. Restrict access or retire the separate reporting database if copies cannot be retained. Use a fresh reporting database after replacing the source world or restoring an older SQLite backup.

## Test the copy before rollout

Run **Reporting integration** in GitHub Actions to exercise disposable MySQL 8.4 and MariaDB 11.4 services. The workflow tests the SQL and cursor logic with a failed transaction, fresh connections, rollback status changes and deletion. It never reads hosting credentials. Separately check verified TLS, restart and a disconnected network on a staging server before relying on a production report.

## What remains for primary external storage

The reporting tables cannot restore a world. SQLite still owns checkpoints, claims, recovery images and receipts. A primary backend needs database-specific migrations, exclusive server ownership, atomic sequence allocation, handling of lost commit responses, and verified rollback, restore, retention and failover tests on both engines. Keep stopped-server backups of the world and SQLite together.
