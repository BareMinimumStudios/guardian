# Recover an interrupted item operation

## While the server is still online

Keep the affected players online with their menus closed and containers loaded. The administrator who started the operation should run the matching check first. If it reports success, stop there.

| Operation | Check saved and live inventories | Finish an interrupted write |
| --- | --- | --- |
| Inventory restore or undo | `/guardian inventory restore reconcile` | `/guardian inventory restore repair <operation UUID>` |
| Item rollback | `/guardian rollback-items reconcile` | `/guardian rollback-items repair <operation UUID>` |
| Item redo | `/guardian restore-items reconcile` | `/guardian restore-items repair <operation UUID>` |
| Creative deletion recovery | `/guardian recover-items reconcile` | `/guardian recover-items repair <operation UUID>` |

**Repair writes items.** Copy the operation UUID from the interruption message, not a checkpoint ID or confirmation token. The UUID authorizes finishing that specific operation in its original direction. The requester still needs the original permissions. Guardian requires the same running process, exclusive retained ownership, an unacknowledged recovery journal and matching complete images. Each live and saved slot must match its original or intended value. Equipment files must also pass the complete equipment check.

Guardian writes only unfinished slots, saves the affected inventories, reads them back and verifies the durable receipt before releasing protection. Unrelated changes, invalidated owners, failed saves and ambiguous results keep protection in place. Never delete a journal to unlock an inventory. If online checks cannot establish ownership or the server restarted, follow the offline procedure below.

## SQLite startup after a crash

Guardian 0.4.3 checks metadata, recovery journals and inventory checkpoints after an
unexpected stop. This leaves unrelated history pages and database-wide allocation
consistency unchecked. Keep backups. If you suspect damage, schedule downtime and
add `-Dguardian.sqliteCheck=full` to the JVM arguments for one startup. Remove it
after verification. A large database can take a long time to scan. Neither mode
repairs corruption or bypasses unresolved inventory protections.

## When startup can finish a restore

On a dedicated SQLite server, Guardian checks a single interrupted player checkpoint
restore before gameplay. If every saved slot and supported equipment item matches
the protected target, Guardian verifies the journal and records completion without
rewriting the player file. This also applies to checkpoint undo.

If the files differ, a check fails, or several operations are pending, Guardian
keeps protection in place. Check the console for the player, operation ID and
failed check. Follow the preview steps below before making any changes.
Operator status does not override these checks.

## Preview, confirm, restart

1. Stop the server normally if it is still running. Keep the matching world, player files,
   Guardian configuration and `guardian.sqlite` together. Use the same server installation,
   world selection, mods and exact Minecraft version used to record the rollback. Keep a stopped-server backup before
   repair. Guardian's normal startup refusal reports the unresolved operation UUID; the
   online `/guardian rollback-items recovery` diagnostics also list retained operations.
2. Add this **JVM argument**, replacing the placeholder with that exact UUID:

   ```text
   -Dguardian.itemRecovery=preview:<operation UUID>
   ```

   Put it before `-jar` in a Fabric launch command, or on its own line in NeoForge's
   `user_jvm_args.txt`. A server host may label these Java arguments or startup flags.
   This is not a Minecraft chat command or a server program argument.
3. Run the server once. Guardian takes the real exclusive world and database locks, stages
   recovery, prints the selected world, affected files and an exact confirmation flag, then
   exits. World/player file contents are unchanged by preview. Existing interrupted journal
   bookkeeping may advance `APPLYING` to `RECOVERY_REQUIRED` when SQLite opens.
4. Check the world and operation, then replace the preview argument with the **entire flag
   printed by that preview**, in this form:

   ```text
   -Dguardian.itemRecovery=apply:<operation UUID>:<token>
   ```

   Run once and wait for `GUARDIAN_ITEM_RECOVERY_COMPLETE`. All staged target files and the
   durable completion receipt must verify before protection is released. Neither maintenance
   run starts gameplay or accepts player connections. Success exits with code 0; refusal
   exits with code 2. These markers appear in the server log/console.
Keep normal startup and other file-changing tools stopped between preview and apply. Even a
normal startup that refuses gameplay can resave region data during shutdown. If a staged
file changes, recovery refuses it; rerunning preview does not discard the existing plan.
Preserve the database, files and recovery copies for review rather than deleting protection.

5. Remove the maintenance argument, then start normally. If more protected operations exist,
   startup reports the next one; preview and confirm each separately.

For a protected operation still in `PREPARED`, no item setter was admitted. Preview instead
prints `GUARDIAN_ITEM_RECOVERY_UNSTARTED` and a cancellation confirmation. Apply prints
`GUARDIAN_ITEM_RECOVERY_CANCELLED_UNSTARTED`, releases only that operation's claims and makes
no inventory-file changes. It works even when an initial player save never created a file.

## If repair is interrupted

Keep the database, world and `guardian/item-recovery/` directory together. Leave gameplay
stopped and repeat the same apply flag and token. Recovery accepts a mixture of exact staged
before/after files, skips files already repaired and finishes the remaining replacements.
Protection remains until every target and the receipt verify. If the last replacement
succeeded but journal completion did not, the same retry can complete that receipt.

An already completed or cancelled operation reports `GUARDIAN_ITEM_RECOVERY_ALREADY_RESOLVED`
without rewriting files. An old token cannot reapply repaired contents over later gameplay.
Never delete journal rows or recovery copies to bypass a refusal.

## What is checked and retained

- Every slot of an affected inventory must match its recorded original or expected immutable
  snapshot. Counts and saved Data Components must match exactly, including unchanged slots.
  A mixed partial image can be finished; an unknown third state is refused.
- Player UUID, saved data version, chunk coordinates/full status, physical block state and
  native container type are verified. Unrelated player/chunk NBT is retained.
- Preview stores complete before/after copies of only the affected player `.dat` and region
  `.mca` files under `guardian/item-recovery/<operation UUID>/`, with a checksummed `plan.bin`.
  The plan binds the journal images, canonical world path, file hashes and confirmation token.
  These copies can contain unrelated player/chunk data; protect them like server backups.
- Confirmation checks every target's complete file hash before replacement, including
  unrelated contents. Missing, corrupt or third-state files/copies stop repair. Each target
  is installed through an atomic replacement on its own filesystem, forced to storage and
  read back. No in-place overwrite fallback is used.

## Limits

SQLite only; supported exact vanilla block inventories and complete recorded player images.
The baseline and 1.21.4/1.21.5 use 41 slots; newer experimental targets use 43.
Recovery requires the same Minecraft data version as the recorded images.
The online limits remain 50 source transactions, 8 inventories, 64 final changed slots and
2 MiB of full inventory snapshot data. New online operations save their original images
before admitting item writes and validate the expected native recovery representation.
Expected affected chunks must be at most 512 KiB uncompressed; external `.mcc` chunk streams
are refused before item writes. Custom storage, loot-backed containers, unsupported saved
item fields and mismatched data versions are refused.

A recovery file is limited to 128 MiB, with at most 512 MiB of committed before/after copies
per operation. Leave additional disk space for staging and a replacement temporary file.
Copies are retained for review; there is no automatic cleanup. An interrupted preparation
without a committed manifest can be previewed again, subject to the bounded directory limit.

Older interrupted operations may lack a saved original baseline or contain unsupported data.
Recovery refuses those conflicts rather than guessing. Preserve the refusal log and copies
for individual review; a consistent backup remains the fallback when images cannot be proven.
Do not run editors or another server against these files during maintenance. Uncooperative
writers, arbitrary mod storage, hardware failure and remote-filesystem durability are not
certified. Both-loader tests cover real process interruption and restart, not power loss.

See [validation evidence](validation/item-recovery-alpha85.json) and the
[online rollback contract](ONLINE_ITEM_ROLLBACK.md). Connected-client and production-pack
acceptance remain pending.
