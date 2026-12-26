# Changelog

All notable changes to Guardian will be documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
Guardian uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html). Runtime jars include their Minecraft version and loader.

## [Unreleased]

## [0.5.0] - 2026-12-26

### Added

- Optional MySQL and MariaDB reporting for block and item history, with automatic reconnection and rolling purge reconciliation.
- Explicit online repair for interrupted inventory restores, item rollbacks, redo and creative recovery while Guardian retains ownership.
- Experimental Fabric and NeoForge targets for Minecraft 26.3 and 26.4.
- Block previews show up to three skipped changes with record IDs, coordinates and reasons.

### Changed

- Ground pickups, hopper transfers, standalone inventory actions, container clicks and direct block interactions now encode only changed slots. Repeated failed pickups no longer compress the player’s entire inventory. Crafting retains complete snapshots and reuses identical default item data within a read.
- Updated both Gradle wrappers to 9.9.4. Manual releases default to preparation only and support individual Minecraft versions and storefront loaders.
- Refreshed the Guardian icon, banner, README and shared listing with 30-pixel navigation buttons.

## [0.4.3] - 2026-12-17

### Added

- SQLite maintenance with read-only retention previews, configurable size warnings, background health checks and offline compaction.
- Optional automatic history cleanup with separate retention periods and rollback safeguards. Automatic deletion is disabled by default.

### Changed

- After a crash, Guardian checks SQLite metadata, inventory checkpoints and recovery journals without scanning the entire event history. Unresolved inventory operations still block gameplay. Use `-Dguardian.sqliteCheck=full` to request a full scan during maintenance.
- Startup logs identify the current database step and report progress during long SQLite checks.
- Modrinth builds now default to Minecraft 1.21.1, 1.21.11, 26.1.2 and 26.2 on both loaders. Older ports remain available individually or through the full build option.
- Dedicated SQLite servers can finish a single interrupted inventory checkpoint restore or undo at startup when every saved slot and supported equipment item matches the target. Guardian leaves player files untouched.

### Fixed

- Inventory reconciliation now identifies the affected player and failed check, including the slot number when available.
- Repeated reconciliation requests no longer show a stale failure while verification is running.

## [0.4.2] - 2026-12-01

### Changed

- Updated the Guardian core to Bare Minimum License 1.1.
- Replaced the packaged icon and storefront banner with the new Guardian shield artwork.
- Modrinth upload jobs recheck only the jar they upload after the full bundle passes preflight.

## [0.4.1] - 2026-11-27

### Changed

- Modrinth uses the same version names as CurseForge, such as `0.4.1+1.21.1-fabric`.
- Combined releases build and verify the Minecraft 1.21.1 jars once for GitHub, CurseForge, and Modrinth. Modrinth-only releases skip the separate GitHub and CurseForge build.
- All release destinations use the same dated changelog entry for every supported Minecraft version.
- Upload preparation selects the exact release jars, so older local jars can stay in the build folder. Jar validation reads the class headers when checking Java compatibility.
- Entity, fluid, and player activity writes reuse prepared statements within each audit batch.

### Fixed

- CI retries configuration cache verification once if Gradle successfully stores a fresh entry. Verification still requires confirmed reuse.

## [0.4.0+1.21.1] - 2026-11-21

### Added

- Optional Open Parties and Claims 0.33.0 structure claim protection with configured structure IDs, a configurable 50-block default buffer, staff/admin/server-mode reservations, bounded background metadata reads and queued-claim checks. Existing claims are preserved.
- Full online checkpoint restore and undo for ender chests and supported equipped items: Trinkets, Curios, Accessories, Cosmetic Armor Reworked, Tool Belt, Backpacked and Traveler's Backpack, where available for each loader/version.
- Read-only checkpoint pages identify ender-chest and named equipment slots. Equipped bag and belt item data is preserved.
- Targeted interruption recovery covers the complete player image and separate cosmetic armor file, with exact saved-file proof before releasing protection.

### Fixed

- Native Curios slot validity is checked before restoration; equipment layout or mod-version changes are refused instead of producing a partial restore.
- Equipment ownership and asynchronous data-pack reloads exclude each other until native work finishes, including cancelled reload observers.

### Changed

- Bound build concurrency to two Gradle workers, disable parallel project builds and run Kotlin compilation inside the existing Gradle process.
- Reuse CI dependency caches, remove redundant clean/rebuild steps and avoid a second push build for release tags. Tests and configuration-cache verification remain enabled.
- Publishing accepts stable releases and numbered prereleases, derives the current release from the build version, and checks release classification when retrying an upload. Upload files are sent one at a time.

## [0.4.0-alpha.102+1.21.1] - 2026-11-20

### Fixed
- Inventory backups and restore admission recognize the normal crafting grid when mods append equipment slots to the personal menu. Extra mod slots remain outside inventory backups; occupied cursor and crafting slots still block capture and restoration.
- Automatic backup scheduling supports negative and wrapped monotonic timer values.
- Empty backup lists report the loaded capture setting. Status includes the last capture skip reason instead of hiding it behind a count.

## [0.4.0-alpha.101+1.21.1] - 2026-11-20

### Added

- Full player inventory checkpoints with immutable item component data, manual capture, opt-in periodic capture and a read-only viewer.
- Confirmed online checkpoint restoration under a separate administrator permission, with an atomic before-checkpoint for undo and existing protected interruption recovery.
- Bounded retention that preserves recovery authority, capture/save timings and exact Minecraft-version checks.

### Changed

- Storage schema 30 and configuration version 20. Existing history and recovery receipts migrate without losing their source claims.
- Covering indexes remove full checkpoint-table scans from budget checks and offline-name lookups. Query-plan and upgrade tests preserve protected images and claims.
- Checkpoint lists accept optional player/time filters; each game/loader jar contains its exact target version for recovery validation.

## [0.4.0-alpha.100+1.21.1] - 2026-11-19

### Added

- Redo a completed, saved item-transfer rollback with `/guardian restore-items`: list recent operations, preview an operation UUID, then apply and confirm. Separate restore permissions are required.
- Persist the link to the original rollback and prevent duplicate redo. Full saved inventories, current history, exclusive ownership and actual saved-state checks remain required. Interrupted redo uses the existing protected recovery procedure.

### Changed

- Upgrade the database to schema 28 while preserving existing transfer and creative-recovery journals. Back up before updating; older jars cannot open the upgraded database. Configuration version 19 is unchanged.

### Fixed

- Correct player inventory previews on Minecraft 1.21.4 and 1.21.5: these targets have 41 persistent slots, rather than the 43 used by newer versions. Exact size and ownership checks remain in place.

## [0.4.0-alpha.99+1.21.1] - 2026-11-19

### Added

- Recover supported creative inventory deletions with `/guardian recover-items preview`, `apply` and `confirm`. Recorded names, damage and other item components are preserved. Conflicting slots, newer history and repeat recovery are refused.
- Alpha testing builds for Fabric and NeoForge on Minecraft 1.21.4 through 1.21.11, 26.1.2 and 26.2, alongside the retained 1.21.1 builds. Each file targets exactly one Minecraft version and loader.
- A Modrinth upload workflow with a dry run, per-version and loader selection, artifact checks and retries that skip identical existing versions. It uses the existing organization token through GitHub Actions.

### Changed

- Avoid redundant item payload scans during rollback planning while retaining conservation and ownership checks. Reuse the transfer action whitelist.
- Stream publishing checksums and avoid fetching version history during the initial Modrinth access check. Index existing versions once for upload preflight.
- Update the version catalog to alpha.99 validation results and remove references to other audit mods.

- Upgrade the database to schema 27 while preserving existing rollback journals and protected images. Back up before updating; older Guardian versions cannot open the upgraded database.
- Keep creative recovery separate from conserving item-transfer rollback. Full historical inventory backups and item redo remain unsupported.
- Update the Gradle wrappers to 9.9.1 with verified distribution checksums. Java remains 21 for 1.21.x and is 25 for 26.x.
- Document the recovery commands, optional history filters and automated validation limits. These are alpha testing builds; connected-client and production-modpack acceptance remain separate.

### Fixed

- Verify prepared release-note hashes before uploading, alongside the runtime jar hashes.

- Restore and redo block-entity data when the block state is unchanged, including recorded container names. Validate payloads before mutation and verify the resulting state.
- Align the baseline logging API with Minecraft and include shared classes and SQLite in the NeoForge development launch.

## [0.4.0-alpha.94+1.21.1] - 2026-10-29

### Added

- Opt-in vanilla `/msg`, `/tell` and `/w` history. `/guardian whispers` searches sent and received messages with separate staff permission, paging and bounded export.
- Opt-in `/guardian spy whispers on|off` and `/guardian spy commands on|off`. Subscriptions last for the session, recheck permissions and limit live output. Command arguments remain separately opt-in; authentication commands remain excluded.
- Schema 26 recipient fields preserve older history. Global old-history purge includes whispers; scoped world/type purges retain them. Back up before upgrading; older jars cannot open schema 26.

## [0.4.0-alpha.95+1.21.1] - 2026-11-01

### Added

- Personal live-spy player/command filters, status and all-channel off controls. Filtering changes only the staff viewer's feed.
- Bounded literal chat/whisper/command text searches with highlighted matches, quoted phrases and preserved paging.
- Content-free activity query timing counters in status and suppression counts after live-output bursts.

### Changed

- Render activity history and spy output with category labels, short ages, distinct player names and neutral text. Long messages use a short preview with full text and exact details on hover.
- Reuse one formatted message across matching spy viewers per event. Keep current permission checks, audit durability and capture exclusions.
- Document broad filter-free history searches and radius-only searches prominently. No schema or config upgrade is required.

## [0.4.0-alpha.96+1.21.1] - 2026-11-03

### Changed

- Use adaptive spatial transaction lookup: sparse radius/bounds scopes can start from the location index; dense scopes retain streaming lookup.
- Load a transaction page's complete event-time container locations together instead of querying each transaction separately. Ordering, filters and immutable slot snapshots are preserved.

### Added

- Content-free transaction queue/query/delivery and item rollback stage timings in `/guardian status`. Confirmation timing excludes the wait for a staff confirmation token.
- Isolated 200,000-record SQL and shipped-JDBC benchmarks, including alpha.95 comparison and saved online rollback regression on both loaders. No schema/config migration, durability reduction or safety-check removal.


## [0.4.0-alpha.93+1.21.1] - 2026-10-29

### Fixed

- Skip sealed loot inventories before reading items. Guardian no longer generates unopened loot during direct capture or lets a spectator's interaction bypass Minecraft's sealed-container restriction.
- Check both halves of combined inventories and sealed entity inventories without calling their item getters.
- Keep block/item radius searches consistent at extreme coordinates instead of overflowing their distance or SQL bounds.
- Omit zero-quantity hopper routes when another item was only rearranged within the same inventory.
- State explicitly in both setup guides that the separate WorldEdit adapter is Fabric only.

## [0.4.0-alpha.92+1.21.1] - 2026-10-25

### Added

- Record chest and hopper minecart menu transfers with stable entity UUIDs and historical locations. Inspect a cart to follow its history after movement.
- Extend opt-in hopper logging to observed cart endpoints and successful dropped-item collection. Keep actual native destination selection and exclude failed full-inventory attempts.
- Record lectern book insertion/removal in item history, with separate opt-in book, opening and page history through `logging.lecternInteractions` and `c:lectern`.
- Upgrade existing history to schema 25 for entity inventory payloads and their lookup index. Preserve old block, player and crafting payload formats.

### Changed

- Rewrite the public README around installation and common tasks; move command details to a separate guide and clarify both loader descriptions.
- Config version 18 adds the lectern switch. Minecart, collection and lectern audit records remain excluded from recovery.

## [0.4.0-alpha.91+1.21.1] - 2026-10-25

### Fixed

- Capture accepted Supplementaries Squared plaque text, dye, glow and wax changes through its existing optional Supplementaries text-holder path. Plaque descriptions and filtered literal hover details are distinct from ordinary sign panels.
- Record accepted copper waxing, wax removal and oxidation scraping as player block changes, including shaped and functional copper blocks. Failed/no-op attempts do not create changes; descriptions distinguish each operation.

## [0.4.0-alpha.90+1.21.1] - 2026-10-25

### Fixed

- Explain unavailable inventories in item rollback previews with the affected player or container coordinates and the specific failed check. Distinguish open menus, occupied cursor/crafting slots, unsupported inventory implementations, offline players, unloaded/replaced containers, sealed loot and snapshot failures.
- Report inventory activity and identity/state changes detected during final preview validation. Show at most eight detailed owners and summarize the remainder; item contents and component payloads are not printed. Eligibility and apply safeguards are unchanged.

## [0.4.0-alpha.89+1.21.1] - 2026-10-25

### Fixed

- Record accepted sign dye, glow-ink, ink-sac and wax-state changes under the existing opt-in sign capture setting, with distinct descriptions and filtered plain-text details.
- Add optional Supplementaries signpost/notice-board text capture and direct display item history for notice boards, Amendments hanging signs, Vinery/Foundation racks and Bakery/Farm & Charm storage. Capture before/after component-aware slot contents without granting interaction rights.
- Record the amount actually received from ground items, including partial pickups. No-op pickups and failed display interactions do not create transfer records.
- Let the read-only item viewer's previous/next transaction buttons continue across search result pages, removing redundant outer page arrows.

### Changed

- Advance the database compatibility marker to schema 24 for the new item action names. Upgrades retain existing history; older builds refuse the new schema. Direct display and ground-pickup history remains excluded from item rollback.

## [0.4.0-alpha.88+1.21.1] - 2026-10-25

### Fixed

- Include authorized command/entity/fluid history nodes in the initial login command packet. Minecraft sends that packet before inserting the joining player into its UUID map; requiring an already registered identity there incorrectly hid the nodes until a later permission refresh.
- Keep current permissions and connected-player identity checks for history execution and deferred results. Gate command-history queries before dispatch as well as on completion. No capture setting, data format or permission requirement is relaxed.

## [0.4.0-alpha.87+1.21.1] - 2026-10-25

### Changed

- Refresh only changed player-inventory display copies in the read-only item UI. Keep exact count/component comparison and full authoritative correction after clicks. Rebuild history cards only for navigation or new results.
- Use shorter inventory-owner labels while retaining full UUID tooltips. Clarify loading, empty and unavailable states; hide stale cards while a search is pending.
- Optimize exact-container item-history searches through the existing location index. Preserve filters, complete transaction context, stable ordering and pagination; broader query shapes and saved formats are unchanged.
- Consolidate the release/validation documents around the frozen feature list, current CI and remaining client/approval gates. Retain historical JSON evidence separately.

## [0.4.0-alpha.86+1.21.1] - 2026-10-25

### Added

- Read-only item transaction menus for Fabric and NeoForge using the vanilla chest protocol. Add `/guardian transactions ui [filters]`, result/transaction/changed-slot navigation and `/guardian inspect ui` for the selected container.
- Show aligned before/after changes with recorded counts, IDs, ownership, time, actor and action. Keep historical component data in immutable history; use plain vanilla icons and labeled placeholders for modded items without decoding or transmitting recorded components.
- Keep all displayed slots virtual, including the player inventory area. Refuse inventory movement, correct client predictions and discard late lookup results after closure or authority loss. Reuse current lookup/inspect permissions and existing bounded history queries without new dependencies or schema changes.

## [0.4.0-alpha.85+1.21.1] - 2026-10-25

### Added

- Confirmed maintenance recovery for protected partial item rollbacks on Fabric and NeoForge. Preview stages targeted player/region files without changing their contents; confirmation finishes the recorded expected inventories and verifies the durable receipt before releasing protection.
- Retain checksummed before/after file plans, exact Data Component snapshots and same-token retries after interrupted file replacement. Refuse conflicting inventories, unrelated file changes, damaged plans and unsupported native data. Keep gameplay stopped throughout maintenance.
- Cancel protected unstarted admissions through a separate maintenance confirmation without creating or rewriting inventory files. Document the operator procedure, limits and retained copies.

### Fixed

- Save and verify every original owner before admitting rollback item writes, so interrupted operations have a recoverable baseline. Validate native saved representations before writes and refuse external chunk streams or expected chunks above 512 KiB uncompressed.
- Point protected-startup diagnostics to targeted recovery instead of requiring a whole backup restore as the only documented option.

## [0.4.0-alpha.84+1.21.1] - 2026-10-24

### Added

- Confirmed online item transaction rollback for bounded supported vanilla containers and idle online player inventories. Add `rollback-items apply`, requester-bound confirmation/token suggestions, separate `guardian.rollback.items` permission and conservative retained-operation reconciliation.
- Install detached native backing lists, including player compartment aliases, and one-use audited setter capabilities. Return fresh mutable lists only after actual saved inventories and the durable receipt are verified. Preserve protection on interruption and stop gameplay on restart with an unresolved protected journal.
- Document supported transfers, limits, temporary server-wide inventory coordination, cancellation, backup requirements and the absence of partial replay/offline repair. Add ownership, setter, completion and startup regression coverage.

### Fixed

- Keep startup validation between opening storage and starting the audit writer. Handle protected-journal refusal through a normal server stop request, including Fabric's early initialization lifecycle.

## [0.4.0-alpha.83+1.21.1] - 2026-10-24

### Added

- Begin the explicitly requested online item rollback implementation with detached inventory storage. Its backing image contains immutable encoded snapshots; reads cannot expose live stack/component aliases, ordinary list writes refuse, and release produces fresh mutable items. Native inventory installation and public apply remain unfinished.
- Add regression coverage for retained inputs, returned item/component changes, iterator/sublist writes, compare-and-replace conflicts, malformed payloads, release, thread confinement and unsupported inputs. Record the bounded online ownership and persistence acceptance contract.

## [0.4.0-alpha.82+1.21.1] - 2026-10-24

### Added

- Bounded filtered JSONL exports for block, item, chat, session, command, entity and fluid history, with generated server-side filenames and preserved native snapshots.
- Independent level-four export permission plus category grants, requester cancellation, current-permission checks, partial-file cleanup and file/payload/directory limits.
- Tests for JSON/control-character handling, binary round trips, read-only queries, filters, file limits, quotas and cancellation.

### Changed

- Ignore generated export directories in Git. Schema 23/config 17 are unchanged; export adds no history migration or import/restore behavior.
- Use the non-deprecated, non-loading chunk-coordinate check in sign capture; behavior is unchanged.

## [0.4.0-alpha.81+1.21.1] - 2026-10-24

### Fixed

- Recheck current player permissions before returning cached filter completions after operator removal.

### Added

- Opt-in accepted player sign-text history for both sides of supported standing, wall and hanging signs, using immutable before/after block snapshots.
- `c:sign` lookup filtering and left-click inspection summaries with literal, filtered before/after text on hover.

### Changed

- Schema 23 marks the new cause without rewriting stored payloads; config version 17 adds disabled `logging.signTextChanges`.
- Sign-edit recovery remains read-only; existing confirmed protected block-history purge includes these rows. No-op, waxed, wrong-editor and oversized observations do not invent successful edits.

## [0.4.0-alpha.80+1.21.1] - 2026-10-24

### Added

- Multi-user inclusion/exclusion and exact block-type inclusion/exclusion for block rollback, restore/redo and their read-only previews.
- Token-aware recovery completion for player lists, exclusions and block IDs, with permission checks on cached completion requests.

### Changed

- Reuse history-query filters before the recovery record cap while preserving operation ordering, live-state conflicts, unsupported/unloaded refusals and journal ownership. No schema/config migration or item apply is added.

## [0.4.0-alpha.79+1.21.1] - 2026-10-24

### Added

- Exact world and included/excluded block/item filters for purge, with token-aware dimension/resource completion and explicit scope in preview and confirmation.
- Isolated cross-backend tests for scoped selection, whole-transaction matching, immutable scope, confirmation rechecks, the shared cap, cancellation and atomic index/completeness-marker updates.

### Changed

- World-scoped purge retains activity and unlocated inventory history. Type-scoped purge selects only block/item history and retains entity/frame, fluid and activity records.
- Preserve fixed expiring confirmation, global recovery protections and the 1,000-record shared limit. No schema/config migration or automatic deletion is added.

## [0.4.0-alpha.78+1.21.1] - 2026-10-24

### Added

- Independent opt-in piston and falling-block history with persisted correlation IDs, exact `m:` searches and inspection links.
- Bounded verification of settled piston endpoints; distinct falling departure and successful landing phases so failed drops do not imply delivery.

### Changed

- Schema 22 adds nullable movement ID/phase fields and an index while preserving old payloads. Config version 16 adds disabled piston/falling settings. Public movement recovery remains read-only; existing confirmed block purge applies.

## [0.4.0-alpha.77+1.21.1] - 2026-10-24

### Added

- Independent opt-in standard crop/tree growth, supported player bone-meal changes and natural leaf decay, with `c:growth`/`c:decay` filters and clear age/decay summaries.
- Net-change aggregation for tree and bone-meal operations so failed/no-op attempts do not create temporary growth history.

### Fixed

- Defer NeoForge environmental item history until final placement acceptance. Denied bone-meal and ignition changes restored by the loader no longer leave false records.

### Changed

- Schema 21 marks growth/decay cause-code compatibility without rewriting existing payloads. Config version 15 adds disabled `environment.growth`/`environment.leafDecay`. Public environmental recovery remains read-only.

## [0.4.0-alpha.76+1.21.1] - 2026-10-24

### Added

- Independent opt-in fire and explosion block history, including supported ignition tools, burning/extinguishing, standard explosion mutations and reliable actor metadata.
- `c:`/`cause:` block-history filters with suggestions, filtering before pagination and distinct ignition/burning/extinguishing wording.

### Changed

- Config version 14 adds default-off `environment.fire` and `environment.explosions`; schema 20 is unchanged. New rows reuse existing cause codes and block-history purge. Public rollback/restore excludes fire/explosion causes pending separate recovery validation.

## [0.4.0-alpha.75+1.21.1] - 2026-10-24

### Added

- Opt-in natural fluid history for supported scheduled spread, level changes, recession and standard fluid-formed blocks on Fabric and NeoForge. Add `a:flow`/`a:form` filters and before/after fluid amounts.
- Bounded temporary player-source traces with conservative unknown attribution, chunk-unload invalidation and no restart backfill.

### Changed

- Schema 20 preserves existing fluid history while allowing unknown actors and nullable recorded amounts. Config version 13 adds `fluids.naturalFlow`, disabled by default. Fluid restoration remains unavailable.

## [0.4.0-alpha.74+1.21.1] - 2026-10-24

### Added

- Include old entity, item-frame and fluid history in confirmed purge. Preview and completion show separate entity/frame and fluid counts within the same global 1,000-record batch.

### Changed

- Retain the existing minimum age, fixed preview keys, expiring requester-bound confirmation, current permission checks, cancellation and recovery protection. Entity/fluid-only deletion does not advance the item-history completeness marker. Schema 19 and config version 12 are unchanged; upgrading alone deletes nothing.

## [0.4.0-alpha.73+1.21.1] - 2026-10-24

### Added

- Opt-in normal/glow item-frame placement, displayed-item/rotation and destructive removal history on both loaders, with immutable Data Component-aware item snapshots. Item removal and frame destruction are distinct; chunk unloads do not count as breaking.
- `a:frame`, `a:frame-place`, `a:frame-remove` and `a:frame-change` entity filters and suggestions. Frame inspection uses the exact entity UUID, requires both inspector and entity-history permissions, and consumes clicks without changing the display.
- Additive schema 19 frame payloads and configuration version 12 with `entities.itemFrames` disabled by default. Frame history remains read-only and outside rollback/purge.

## [0.4.0-alpha.72+1.21.1] - 2026-10-24

### Added

- Opt-in read-only player bucket fluid placement/removal history on Fabric and NeoForge, including supported waterlogging and actual adjacent fallback targets. Unchanged, failed, null-player and vaporized-water operations do not create persistent-change records in the tested paths.
- `/guardian fluids` and `/co fluids`, separate level-two `guardian.fluids` access, action/player/time/location/fluid-resource filters, tab completion, hover details and pagination.
- Schema 18 fluid records and configuration version 11 with `fluids.bucketChanges` disabled by default. Existing block/entity/item/activity history is preserved; fluid records remain outside rollback and purge.

## [0.4.0-alpha.71+1.21.1] - 2026-10-24

### Added

- Separate opt-in taming and breeding history on Fabric and NeoForge. Successful standard animal/horse tame transitions retain the verified player owner. Accepted standard animal births retain offspring and parent identities with Minecraft's available breeding credit.
- `a:tame` and `a:breed` entity-history filters and tab completion, concise summaries and parent identities on hover. Repeated tames, disabled capture and tested NeoForge tame/baby/child-insertion cancellations create no extra records.
- Additive schema 17 parent fields, config version 10 with both new switches disabled by default, and storage/upgrade/presentation regression coverage. Entity history remains read-only and outside purge.

## [0.4.0-alpha.70+1.21.1] - 2026-10-24

### Added

- Separate opt-in entity death and custom-name capture on Fabric and NeoForge, with immutable identity, position, plain names and damage-source attribution. Standard name tags retain player attribution; tracked-entity checks avoid load-time rename records.
- `/guardian entities` and `/co entities` with independent level-two `guardian.entities` permission, death/rename actions, actor/time/location/type/UUID filters, tab completion, hover details and paged results. Current permissions are checked again before deferred output.
- Additive schema 16 entity storage and regression coverage for persistence, upgrades, filtering, presentation and event bounds. Entity history is read-only and remains outside existing purge categories.

### Changed

- Upgrade the server configuration to version 9 with `entities.deaths` and `entities.nameChanges` disabled by default. Document supported hooks, attribution limits and database growth considerations.

## [0.4.0-alpha.69+1.21.1] - 2026-10-24

### Added

- Opt-in parsed player command logging, off by default, with a separate argument-capture switch that is also off by default. Common authentication/private/Guardian roots are excluded; nested wrappers retain root names only. Additional custom root exclusions and bounded plain-text sanitization are supported.
- `/guardian commands` and `/co commands` history with user/time filters, exclusions, paging, order controls and a separate `guardian.commands` permission (operator level 3 fallback).
- Schema 15 stores COMMAND activity independently from public chat and session events. Existing activity purge includes old command records.

### Changed

- Record command admission after syntax parsing rather than claiming execution success. NeoForge command events cancelled before parsing completion do not reach capture. Console sources are excluded. No client installation is required.

## [0.4.0-alpha.68+1.21.1] - 2026-10-24

### Added

- Global old-history purge for block, item-transaction, chat and session records, with read-only preview, requester-bound 60-second confirmation, cancellation and a 1,000-record total limit per confirmed batch.
- Separate `guardian.purge` permission with operator-level-four fallback, including NeoForge permission-node registration and current operator-state checks.
- Schema 14 records a transactional history-completeness watermark. Read-only item checks and internal journal preparation refuse history before a purged cutoff.

### Changed

- Preserve pending block histories and internal item recovery data during purge. Keep indexes atomic with deletion, exclude inserts after preview and coordinate purge with existing rollback/restore/item checks. Updating alone removes no history.

## [0.4.0-alpha.67+1.21.1] - 2026-10-23

### Added

- Block restore/redo and read-only restore preview. Restore replays rolled-back history oldest first with a separate `guardian.restore` permission and the existing bounded replay executor.
- Schema 13 distinguishes restore-pending journal work from rollback-pending work while preserving original audit records and payloads. Restored rows can be rolled back again.

### Fixed

- Preserve pre-existing pending rows when a replay skips a conflict, unavailable chunk or failed read instead of clearing their unresolved journal state.

## [0.4.0-alpha.66+1.21.1] - 2026-10-17

### Added

- Add `/guardian rollback preview` and `/guardian rb preview`: bounded read-only simulation of selected newest-first block history, with reason counts and example coordinates. No blocks, claims or rollback journal flags are changed.

### Fixed

- Wait for stopped item-operation hosts to classify their recovery state before standalone scope backend closure. A worker could drain between host polling and the closure check; the regression now runs across 25 schedules.
- Pin the rollback world when the request starts and enforce newest-first planning with zero offset.

### Changed

- Document preview limits and separate apply behavior. Preview shares the existing rollback permission/limits and busy gate; item apply and general restore/redo remain unavailable.

## [0.4.0-alpha.65+1.21.1] - 2026-10-17

### Added

- Search multiple users with comma lists and exclude users with `!` across block, item, chat and session history.
- Include/exclude exact vanilla or modded block/item IDs with `i:`/`include:` and `e:`/`exclude:`. Match before/after identities and exclude whole transactions before pagination.
- Complete comma-separated players, negated player names and currently registered resource IDs while preserving earlier filters.
- Upgrade existing databases to schema 12 with a derived item-ID index backfilled in keyset batches. Preserve source payloads and retry idempotence.

### Changed

- Explicitly refuse extended history filters in block rollback and read-only item previews. Their existing single-player behavior is retained.

## [0.4.0-alpha.64+1.21.1] - 2026-10-17

### Added

- Record ordinary public chat at the shared broadcast boundary, excluding private/command chat types and fully filtered messages. Chat capture is opt-in through `activity.chat`.
- Record login/logout events with UUID, recorded name and timestamp on Fabric and NeoForge, including orderly server shutdown. `activity.sessions` controls session capture independently.
- Add `/guardian chat` and `/guardian sessions` with user/time filters, paging, ordering and separate level-three permissions. Recheck access before deferred results and errors.
- Migrate existing supported databases to schema 11 with idempotent activity persistence and bounded queries. Retain existing block/item history and recovery protection.

### Changed

- Document activity privacy/settings and the remaining connected-client acceptance boundary. Item restoration remains unavailable; command logging is not included.

## [0.4.0-alpha.63+1.21.1] - 2026-10-11

### Fixed

- Wait for the exact inventory-retention observer in the shared journal shutdown drain. Independent completion observers could previously let shutdown report drained before every host agreed, failing the GitHub build.

### Changed

- Repeat the multi-host drain regression across 25 worker schedules and verify the full suite without cached test results.

## [0.4.0-alpha.62+1.21.1] - 2026-10-10

### Fixed

- Stop cached filter, player-name and recovery suggestions when permission is removed.
- Recheck lookup and inspector permissions before deferred history results or storage errors are sent. Permission-provider errors fail closed on these paths.
- Stop further block rollback mutations after permission loss. Finish started journal work, release untouched newly claimed rows and preserve older pending recovery records. Ignore obsolete planning callbacks after shutdown.

### Changed

- Complete server-side permission acceptance on both loaders with real LuckPerms providers and provider-free operator fallback. Connected-client acceptance remains pending; item rollback apply remains unavailable.

## [0.4.0-alpha.61+1.21.1] - 2026-10-09

### Fixed

- Refuse whole item durability callers during retained rollback work before component changes, tool consumption or break callbacks, including NeoForge's additional entity overload.

## [0.4.0-alpha.60+1.21.1] - 2026-10-09

### Fixed

- Refuse vanilla world block replacement, removal and destruction before their side effects during retained item rollback work. Destruction cannot create drops before a refused removal, and NeoForge replacement cannot capture a snapshot before refusal.

## [0.4.0-alpha.59+1.21.1] - 2026-10-09

### Fixed

- Guard component replacement on live loaded containers during journal retention, and refuse the vanilla block-item placement/use caller before world changes, item consumption or food fallback. Detached initialization and ordinary placement remain available.

## [0.4.0-alpha.58+1.21.1] - 2026-10-09

### Fixed

- Refuse NBT replacement of a live loaded block inventory while item journal work is retained. Detached block-entity initialization and ordinary loads outside retention remain available; item apply remains disabled.

## [0.4.0-alpha.57+1.21.1] - 2026-10-09

### Fixed

- Recheck rollback permission during read-only item checks and before delayed results or recovery-ID completion are exposed. Permission loss or a provider failure ends the check without interrupting started reads or releasing persistent claims.

## [0.4.0-alpha.56+1.21.1] - 2026-10-09

### Fixed

- Require operator level 3 for read-only item rollback commands when no explicit permission grant is available, matching the existing block rollback and NeoForge `guardian.rollback` default. Permission providers can still grant or deny the node explicitly.

## [0.4.0-alpha.55+1.21.1] - 2026-10-09

### Fixed

- Use the protected-operation player eligibility checks for read-only item observations. Crafting results, dead or transitioning players and unsupported persistent inventory identities cannot qualify for a preview or live recovery observation.

## [0.4.0-alpha.54+1.21.1] - 2026-10-09

### Added

- Add `/guardian rollback-items cancel` for pending read-only previews and recovery observations. Started reads and persistent recovery claims remain protected.

## [0.4.0-alpha.53+1.21.1] - 2026-10-09

### Added

- Add explicit internal recovery ownership for complete persisted receipts from a previous server process. Fresh leases are revoked before binding and grant read-only access; item replay and command apply remain disabled.
- Wait for admission queries and the actual prior disk prefix before reconciling complete live and saved inventories. Confirm the durable decision and worker drain before releasing ownership.
- Allow bounded explicit retries for unavailable read-only bindings or temporarily unavailable quiescence while retaining the same protected owners.
- Include restart admission queries and recovery workers in shared runtime shutdown accounting. Missing or inconsistent receipts are refused without inventing new claims or freezing inventory access.

### Fixed

- Preserve unresolved restart ownership through failed reads, mismatched saved slots, timeout, cancellation and late commits. A resource-closure callback cannot turn shutdown into an owner release.
- Keep the underlying binding exception available for diagnostics while retaining a plain recovery failure reason.

## [0.4.0-alpha.52+1.21.1] - 2026-10-09

### Added
- Register the protected item operation coordinator in the shared server runtime, with internal admission, cancellation and read-only reconciliation. Both loaders use the same tick order. Item rollback commands still cannot apply changes.
- Wait for actual item journal work alongside audit, history and inventory disk work before closing the shared database, including work that finishes after the last server tick.
- Read fresh interrupted-operation headers off the server thread, classify drained applying intents for recovery without replay, and require complete saved images before releasing retained owners.

### Fixed
- Release legacy drain-only reservations from the actual worker completion signal, avoiding races between copied observers. Explicit protected reconciliation barriers remain mandatory.
- Refuse shutdown authority for another worker's retained lease, reentrant lifecycle callbacks, changed recovery plans and unavailable physical quiescence.
- Explain retained item protection in shutdown diagnostics instead of implying every retained journal means a database shutdown failure.

## [0.4.0-alpha.51+1.21.1] - 2026-10-09

### Fixed

- Saved-player reader closure no longer interrupts running file reads or mistakes failed result futures for actual I/O drain.
- Production runtime database closure waits for the audit writer, history executor and bound disk work to actually finish; a timeout does not authorize closure.

### Added

- Bounded physical I/O accounting with cancellation-resistant drain observers and explicit storage shutdown ownership.
- Read-only bindings for retained revoked inventory owners, without restoring mutation permits or permitting item writes and saves.
- Shutdown regressions for blocked work, queued reads, cancellation, independent database ownership and retained read authority.

Item rollback admission remains disabled in normal startup and commands. Production operation registration and real-client exclusion acceptance are still pending.

## [0.4.0-alpha.50+1.21.1] - 2026-10-09

### Added

- Protected scope admission registers full immutable inventory receipts before applying any item changes.
- Confirmed complete saves now feed atomic durable acknowledgment; protected hosts release runtime owners only after acknowledgment confirmation and actual journal drain.
- Scope-owned read-only reconciliation can release held owners after actual prior disk/journal drain and a confirmed durable decision.
- Real SQLite regressions cover refused admission, failed acknowledgment, cancellation, partial saved recovery, pending disk work and late database outcomes.

The protected coordinator is internal and requires a trusted platform exclusion/quiescence contract. Normal server startup and commands do not admit item rollback operations. Production lifecycle registration and live-client verification remain pending; item rollback apply stays disabled.

## [0.4.0-alpha.49+1.21.1] - 2026-10-09

### Fixed

- Internal operation scopes now tick admitted operations while open, rather than only during shutdown.
- Callback-triggered shutdown prevents further tick admission and inventory writes.

### Added

- Scope-owned cancellation and an explicit actual platform disk-drain gate for backend shutdown.
- Failed or cancelled disk drain keeps the backend open and reports failure; observer cancellation cannot substitute for completion.

This is an internal lifecycle milestone. Durable receipt admission and held-owner reconciliation still need to be connected to the production coordinator. Item rollback apply remains disabled; no dedicated server jars or databases were changed.

## [0.4.0-alpha.48+1.21.1] - 2026-10-09

### Added

- Complete immutable before/expected-after inventory receipts, preserving unchanged and empty slots and item components.
- Read-only saved-state reconciliation with guarded atomic acknowledgment, persistent decision receipts and idempotent recovery after a lost reply.
- Internal Minecraft read-only adapter for complete actual saved container/player data, without forcing new saves.
- Regression coverage for corruption, bounds, stale evidence, partial saves, late decisions, restart, callback stops and full player armor/offhand snapshots.

Database schema is now 10. Legacy marker-only records remain protected without fabricated images. Production admission, lifecycle integration and live acceptance remain pending; item rollback apply stays disabled.

## [0.4.0-alpha.47+1.21.1] - 2026-10-09

### Added

- Durable item-operation protection registered against an exact prepared journal and its owner/source claims before item writes.
- Protected completed operations remain visible in recovery listings and retain owner claims after restart. Cancellation cannot clear protected intent.
- Bounded worker requests and tests for SQLite, the optional DuckDB backend, schema upgrades, late acknowledgments and protected host shutdown.

Database schema is now 9. Protection has no automatic release or replay path. Normal-server admission does not yet register protection; item rollback apply remains disabled.

## [0.4.0-alpha.46+1.21.1] - 2026-10-09

### Added

- Internal ordered shutdown for a bounded group of item rollback hosts: stop admission, drain started journal work, then close its database off the server thread.
- Tests for callback admission, late commits, observer cancellation, pending saves and actual SQLite close/reopen recovery.

Unresolved operations keep their in-process owner protection after database closure. Persistent reconciliation and normal-server lifecycle integration remain pending; item rollback apply stays disabled.

## [0.4.0-alpha.45+1.21.1] - 2026-10-09

### Added

- Internal operation host connecting journal intent, audited inventory writes, complete saved-owner verification and confirmed completion.
- Explicit owner protection through persistent-outcome reconciliation, including late commits after cancellation.
- Regression and live-server checks for complete handoff, partial writes and cancellation during an actual SQLite commit.

Item rollback apply remains disabled pending persistent reconciliation, verified live admission/scheduling and real-client acceptance.

## [0.4.0-alpha.44+1.21.1] - 2026-10-09

### Fixed

- Curse of Vanishing removes cursed items during retained death cleanup instead of letting the ordinary removal guard turn them into drops.
- Inventory binding now refuses dead, disconnected and dimension-changing players until their lifecycle state settles.

### Added

- Combined checks for normal death drops, keep-inventory death, vanishing items and same-level/Nether travel on both loaders.

Item rollback apply remains disabled pending production integration, real-client acceptance and persistent outcome reconciliation.

## [0.4.0-alpha.43+1.21.1] - 2026-10-09

### Fixed

- Respawn preserves the complete player inventory while journal protection is retained. Only the exact vanilla copy receives temporary setter authorization; ordinary writes stay blocked and old rollback permits stay revoked.

### Added

- Live checks for retained respawn and disconnect on both loaders, including all 41 inventory slots, item components and actual player-file contents.

Item rollback apply remains disabled pending remaining lifecycle acceptance, exclusive production integration and persistent outcome reconciliation.

## [0.4.0-alpha.42+1.21.1] - 2026-10-09

### Fixed

- Cleanup during retained journal work now revokes all active operations before menu-owner resolution, preserving pending owner protection through worker drain.

### Added

- Regression checks for normal cursor/crafting item returns during retained cleanup, including audit capture with logging enabled.

Item rollback apply remains disabled pending lifecycle acceptance, exclusive production integration and persistent outcome reconciliation.

## [0.4.0-alpha.41+1.21.1] - 2026-10-09

### Added

- Player inventory binding and audited writes refuse active menus, cursor items, crafting inputs and result items without moving them.
- Bound player sessions permanently reject changed temporary ownership and invalidate their original operation, including pending saved-image completion.

Item rollback apply remains disabled pending coordinated cleanup and the remaining exclusion/integration work.

## [0.4.0-alpha.40+1.21.1] - 2026-10-09

### Added

- Hotbar selection and swaps are refused while journal protection is pending, preserving stacks, components and the selected slot.
- Bulk inventory operations return zero before predicates, extra-container access or cursor changes during pending protection, including count-only calls.

Item rollback apply remains disabled. Insertion refusal still needs coordinated menu cleanup to avoid losing returned items.

## [0.4.0-alpha.39+1.21.1] - 2026-10-09

### Added

- Direct player inventory slot writes and removals are refused while journal protection is pending, without changing the offered stack or inventory.
- Audited player setter authorization remains available during protection; ordinary operations resume after actual journal drain.

Item rollback apply remains disabled pending composite operations, lifecycle handling and trusted production integration.

## [0.4.0-alpha.38+1.21.1] - 2026-10-09

### Added

- Main-thread block-inventory API denial while journal protection is retained, with empty removal results and cancelled void writes.
- Exact audited setter chains remain available without allowing ordinary writes to borrow their authorization.
- Nonblocking uninstall checks that preserve the coordination binding and sessions until journal protection drains.
- Related transfer/menu entry points and unrelated furnace ticks pause during retention to avoid partial moves around blocked block APIs.

Item rollback apply remains disabled pending the remaining mutation/lifecycle guards and trusted production integration.

## [0.4.0-alpha.37+1.21.1] - 2026-10-08

### Added

- Owner reservations retained until their journal worker drains, including after expiry, invalidation, close or stop.
- Revoked retained leases deny write permits and prevent overlapping acquisition until settled journal results are observed.
- SQLite checks for delayed commits and lost acknowledgements while expired owner entries remain reserved.

Retention does not establish physical mutation exclusion. Item rollback apply remains disabled pending live guards and ordered binding shutdown.

## [0.4.0-alpha.36+1.21.1] - 2026-10-08

### Added

- Shared bounded journal worker for asynchronous apply and save-completion protocols.
- Shutdown that rejects new and queued work while retaining actual results from running commits.
- Observable drain before backend disposal, with SQLite restart checks for queued commits, completed commits and lost acknowledgements.

Item rollback apply remains disabled pending mutation exclusion through commit drain and production inventory coordination.

## [0.4.0-alpha.35+1.21.1] - 2026-10-08

### Added

- Asynchronous save-completion protocol with inventory calls on the driver thread and journal work on a separate worker.
- Full journal checks around owner saves and completion, plus a fresh completed-record read before reporting success.
- Explicit reconciliation of stopped or timed-out completion attempts, without cancelling or retrying submitted database writes.

Item rollback apply remains disabled pending complete mutation exclusion and production orchestration.

## [0.4.0-alpha.34+1.21.1] - 2026-10-08

### Added

- Bounded live inventory sessions that pin registered players, physical containers, loaded chunks, block states and complete logical slot layouts.
- Narrow chunk/player saves followed by actual disk readback, full inventory/component comparison and stale identity/lease checks.
- One session per lease, shared bounded player-file reading and cleanup of pending results when sessions or server coordination close.

Sessions verify identities and saved inventory images; they do not certify complete mutation exclusion or mark rollback journals complete. Item rollback apply remains disabled.

## [0.4.0-alpha.33+1.21.1] - 2026-10-08

### Added

- An internal journal-confirmed apply driver that checks full inventory images, waits for committed APPLYING intent and reads it back before calling audited slot setters.
- An asynchronous journal adapter that refuses live-thread I/O and inline/rejected worker execution, with twenty-one new driver and adapter contract tests.
- Recovery-preserving handling of partial writes, setter side effects, lost ownership, journal changes, timeouts and late results after stopping.

Written items are not marked completed. Verified saves, remaining mutation exclusion and a production Minecraft apply port are still required; item rollback apply remains disabled.

## [0.4.0-alpha.32+1.21.1] - 2026-10-08

### Added

- Reserved single-slot writes for current vanilla player inventories and loaded barrels, chests, hoppers, dispensers, droppers, furnaces, blast furnaces and smokers.
- Exact container/slot/stack authorization that consumes the audited setter entry sequence before setter side effects, with immutable before/after checks and data-component-aware restore.
- Conservative refusal of stale identities, unsupported inventories, wrong owners, deferred loot, invalid slots, oversized stacks and off-thread writes.

The primitive remains internal to the unfinished apply path. Item rollback apply stays disabled until remaining mutation exclusion, journaling and saved-state completion are verified.

## [0.4.0-alpha.31+1.21.1] - 2026-10-08

### Added

- Explicit single-owner write scopes backed by a current reservation, with thread checks, callback-lifetime permits and final lease validation.
- Failure cleanup that revokes the original operation without affecting a replacement lease, plus eleven contract tests for stale, escaped, deferred and nested authorization.

This shared-core contract is not connected to Minecraft setters or the save driver. No gameplay guard is bypassed and item rollback apply remains disabled.

## [0.4.0-alpha.30+1.21.1] - 2026-10-08

### Added

- Reservation invalidation before direct block-container slot writes, removals, clearing, loot-table/seed setters and hopper/furnace overrides.
- Guards before loaded block-container NBT reload and Data Component application entry points.

### Changed

- Empty reservation registries skip expiration clock reads and scans on frequent guard calls.

Direct changes proceed normally after cancellation. Detached/off-thread containers, direct mutable lists/stacks, arbitrary overriding methods and verified save/apply remain pending; item rollback apply stays disabled.

## [0.4.0-alpha.29+1.21.1] - 2026-10-08

### Added

- Reservation invalidation before player equipment changes, armor/shield callbacks and player-attributed durability changes, including NeoForge's extra damage overload.
- Player inventory-item tick guards before stack animation updates and item callbacks during reservations.

Equipment changes and combat continue normally after invalidation. Arbitrary mutable stack/list writes, unattributed damage and verified save/apply remain pending; item rollback apply stays disabled.

## [0.4.0-alpha.28+1.21.1] - 2026-10-08

### Added

- Guards for ongoing player item use: start, progress, direct use ticks and completion pause during reservations.
- Reservation invalidation before active release/stop callbacks, allowing ordinary cleanup to proceed on both loaders.

These hooks cover standard LivingEntity use paths for server players. Mutable stack/list writes, arbitrary modded callbacks and verified save/apply remain pending; item rollback apply stays disabled.

## [0.4.0-alpha.27+1.21.1] - 2026-10-08

### Added

- Player item-use and block-use guards before vanilla/NeoForge callbacks, with authoritative inventory resynchronization on refusal.
- Reservation invalidation before direct player inventory setters, insertion/removal, loading, copying, clearing, returning items and hotbar picking.
- Conservative invalidation for modifying bulk clears; count-only queries retain reservations.

Direct inventory changes still proceed normally. Existing uses, direct mutable stack/list writes and the trusted save/apply permit remain separate work; item rollback apply stays disabled.

## [0.4.0-alpha.26+1.21.1] - 2026-10-08

### Added

- Whole-operation reservation invalidation before player disconnect saving, respawn, death, dimension transition and inventory copying on both loaders.
- Cleanup of known participating menu owners, with conservative invalidation when a transitioning player's menu cannot be resolved.

Lifecycle actions still proceed normally. This does not add player/entity audit capture or enable item rollback apply.

## [0.4.0-alpha.25+1.21.1] - 2026-10-08

### Added

- Brewing stand tick guards before fuel, potion, ingredient and timer changes or brewing hooks run.
- Crafter activation guards before recipe assembly, ingredient consumption, output/remainder insertion or ejection, and tick guards before animation timers change.
- Shared automation gating on both loaders, independent of transaction logging.

Brewing and crafter automation pause while any inventory reservation exists. No audit capture or rollback of their recipe transformations is added; item apply remains disabled.

## [0.4.0-alpha.24+1.21.1] - 2026-10-08

### Added

- Dispenser and dropper guards on both loaders, before random slot selection, item reads or behavior/capability callbacks.
- Conservative pause of dispensing during any inventory reservation because custom behaviors and NeoForge handlers can affect owners beyond the visible target.
- Regression coverage for player and block reservations, multiple operations, expiry, shutdown and thread confinement.

Ordinary dispensing is unchanged without reservations. Commands do not acquire reservations yet, and item rollback apply remains disabled.

## [0.4.0-alpha.23+1.21.1] - 2026-10-08

### Added

- Reservation guards that pause vanilla furnace, blast furnace and smoker ticks before fuel, cooking progress or slots change.
- Whole-operation invalidation before loaded container block-state changes, block-entity installation/removal and server chunk unloading, including connected chest halves across chunk boundaries.
- Chunk invalidation regression tests for whole-operation scope, negative coordinates, dimensions, stale leases, expiry, shutdown and thread confinement.

This adds coordination safeguards, not smelting audit capture. Other automation, unsupported modded mutation paths and verified completion saves remain pending; item apply remains disabled.

## [0.4.0-alpha.22+1.21.1] - 2026-10-08

### Added

- Server-side reservation guards for menu click packets, recipe placement, player drops/offhand swaps and creative inventory packets, independent of item audit logging.
- Authoritative inventory resynchronization when reserved clicks are refused, without accepting client-predicted slot contents.
- Pre-creation menu opening guards, including NeoForge's extended opening API, and reservation invalidation before close-time item returns.
- Bounded resolution of verified vanilla menus and physical inventory owners; unknown menus/providers refuse access during active reservations and unknown cleanup invalidates remaining operations.

Commands do not acquire reservations yet. Item rollback apply remains disabled.

## [0.4.0-alpha.21+1.21.1] - 2026-10-08

### Added

- Menu coordination policy for participating player and container owners, with bounded resolution and conservative refusal of unknown menus during reservations.
- Cleanup invalidation that releases affected operations before carried items are returned; unknown cleanup invalidates all remaining reservations.
- Regression coverage for menu access, cleanup, expiry, shutdown and thread confinement.

This is common policy infrastructure. Minecraft menu hooks and item apply remain pending.

## [0.4.0-alpha.20+1.21.1] - 2026-10-08

### Added

- Hopper push/pull reservation guards on Fabric and NeoForge, independent of audit logging and aware of physical chest halves across chunk boundaries.
- Server-owned coordination lifecycle and transfer-gate regression tests.

The guards are verified with active test reservations. Commands do not acquire reservations yet; item apply remains disabled.

## [0.4.0-alpha.19+1.21.1] - 2026-10-08

### Added

- Bounded inventory-owner reservations, operation-scoped mutation permits and whole-operation invalidation for future coordinated item rollback.
- Regression coverage for overlapping owners, stale permits, timeout, thread confinement and save-completion interruption.

Item apply remains disabled. Reservations have no gameplay hooks yet and do not freeze inventories.

## [0.4.0-alpha.18+1.21.1] - 2026-10-08

### Added

- Saved-player main, armor and offhand slot comparisons through the existing read-only recovery command.
- Bounded background player-file reads, exact UUID/version checks and strict saved-to-logical slot mapping.
- Regression coverage for components, file budgets, queue saturation, missing/corrupt data and reader shutdown.

### Fixed

- Late saved-player read completion cannot report success after the reader stops.


## [0.4.0-alpha.17+1.21.1] - 2026-10-08

### Added

- Read-only `/guardian rollback-items recovery saved <operation UUID>` comparison for supported saved vanilla block-container slots.
- Region reads on the owning Minecraft I/O worker after flushing queued writes, bypassing the pending-write read cache.
- Bounded saved-chunk NBT decoding with exact item components, physical slot layouts, position/version checks and sealed-loot refusal.

### Changed

- Saved checks preserve live items, journal phases and claims. They do not serialize current live chunks or enable rollback apply.


## [0.4.0-alpha.16+1.21.1] - 2026-10-08

### Added

- Platform-neutral saved-state completion protocol that requires all participating owner readbacks before a guarded journal completion.
- Fault tests for partial save failures, missing or conflicting readbacks, ownership loss, changed journals, late callbacks and timeouts.
- SQLite restart checks showing that failed completion retains claims and requires recovery, while verified completion retains source claims.

### Changed

- Documented the Minecraft save adapter requirements. The protocol is not connected to commands or live saves; item rollback apply remains disabled.


## [0.4.0-alpha.15+1.21.1] - 2026-10-08

### Added

- Bounded audit-owner watches for item preview and recovery observations.
- Invalidation when captured item or block changes touch a participating owner, including rejected queue submissions and temporary player cursor/crafting activity.
- Regression coverage for concurrent submissions, change-and-return sequences, isolated owners, capacity bounds and lifecycle cleanup.

### Changed

- Captured activity during a multi-tick item check makes the affected owner unavailable, even if its items later return to the same state.
- Watches are released on completion, refusal, timeout and shutdown. They retain owner identities only, with no item snapshots or audit history.


## [0.4.0-alpha.14+1.21.1] - 2026-10-08

### Added

- Read-only item recovery listing and per-operation observations, with suggested commands and operation UUID completion.
- Bounded recovery validation for coherent transfer chains, exact item components, unavailable owners and ambiguous results.
- Live container and player identity checks before returning an item observation.

### Changed

- Item previews repeat the accepted audit barrier and persisted-history checks after reading inventories.
- Preview and recovery checks share one active slot, read only participating item slots and bound retained item payloads to 16 MiB.
- Item rollback apply remains disabled; recovery observations preserve journal phases and claims.


## [0.4.0-alpha.13+1.21.1] - 2026-10-08

### Added

- Asynchronous accepted-prefix audit barriers, acknowledged only after committed batches and a successful storage flush.
- Bounded pending requests, cancellation and explicit failures during startup, shutdown or flush errors.
- Regression coverage for delayed writes/flushes, retries, receipt ownership, concurrent submitters, callbacks and lifecycle failures.

### Changed

- Item rollback previews wait for the accepted audit prefix before lookup and owner-history checks. A ten-second preparation timeout releases its pending barrier.
- Audit submission and shutdown share a short ordering gate; storage I/O and completion callbacks stay outside it.


## [0.4.0-alpha.12+1.21.1] - 2026-10-08

### Added

- Schema 8 logical inventory owner index, written atomically with item transactions and backfilled from existing history in bounded pages.
- Preview checks for excluded newer or equally timed transactions, recorded block changes at a container position, unfinished inventory reservations and claimed source records.
- The same persisted-history checks inside atomic journal preparation, independent of user and region filters.
- Migration, hidden-history, player cursor/grid, source retry, block history and journal-claim regressions on SQLite and the optional DuckDB backend.

### Changed

- Item previews now refuse backends that cannot verify persistent history. Item rollback apply remains disabled.


## [0.4.0-alpha.11+1.21.1] - 2026-10-08

### Added

- Schema 7 item rollback journal with atomic operation entries, persistent inventory reservations and source transaction claims.
- Guarded phase transitions, idempotent preparation, source-payload verification and bounded recovery headers.
- Startup detection of interrupted apply intents without automatic item replay, plus unfinished journal counts in status output.
- Component-aware recovery observations for original, restored, partial, conflicting, unavailable and indistinguishable inventories.
- Restart, overlapping-plan, cancellation, duplicate-source and actual child-process abrupt-stop regressions on SQLite and the optional DuckDB backend.


## [0.4.0-alpha.10+1.21.1] - 2026-10-08

### Added

- Read-only container rollback preview with explicit time and region filters, permissions and tab completion.
- Component/count conservation checks, checks on both transfer endpoints, and reverse-history simulation without changing live items.
- Conservative skips for changed inventories, unavailable owners, temporary slots, unsupported actions, uncertain ordering and dependent older transactions.
- Bounded inventory reads and history limits, with planner regressions and dedicated-server preview checks on both loaders.


## [0.4.0-alpha.9+1.21.1] - 2026-10-08

### Added

- Correlated vanilla inventory and crafting-table transactions, including recipe-book ingredient placement, accepted result takes, bulk crafting, ingredient returns on close, and recipe leftovers.
- Player-owned temporary crafting-grid addresses, distinct from persistent containers and derived recipe previews.
- Crafting summaries that show items gained and ingredients used, with crafting-table coordinates where available.
- Schema 6 and bounded GCT2 slot encoding, retaining reads of existing GCT1 item history and preventing older builds from opening upgraded databases.
- Crafting ownership, component immutability, layout rejection, migration, persistence and presentation regressions; live crafting probes on both loaders.

### Changed

- Vanilla inventory actions are captured with populated crafting grids. Extended menus are still skipped rather than partially recorded.

## [0.4.0-alpha.8+1.21.1] - 2026-10-07

### Added

- Optional `-PbundleDuckDb=true` self-contained build variants with distinct artifact names.
- Clear missing-driver errors before creating database files or locks, with regression coverage for preserving existing data.
- Startup/class-loading and memory observations for both loaders, plus live sealed-loot acceptance.

### Changed

- Standard Fabric and NeoForge jars bundle SQLite only, reducing core downloads to about 12 MiB. DuckDB remains a tested optional integration.
- Default release checks reject DuckDB bundles and core jars over 16 MiB.
- Database settings explain which backend is bundled and that switching backends does not convert existing history.

## [0.4.0-alpha.7+1.21.1] - 2026-10-07

### Added

- Controlled 10/50/100-hopper load results for both loaders, plus live furnace sided-slot and loaded chunk-boundary acceptance.

### Fixed

- Inventory-only actions recorded while a container is open no longer claim that items changed in its other half. The history names the affected inventory and states when the inspected container was unchanged.
- Inspecting an unchanged half of a double chest shows the actual item changes and coordinates of the affected half.

### Changed

- Hopper routes explicitly label their source with `from` and their destination with `to`.
- Reuse immutable default-item payloads within each block-inventory snapshot to reduce repeated encoding under hopper load. Modified component patches retain full codec validation; the cache never survives an inventory read.


## [0.4.0-alpha.6+1.21.1] - 2026-10-07

### Added

- Clickable Previous/Next and ordering controls for filtered block/item history and inspector pages.
- `o:oldest` / `order:oldest` and `o:newest` ordering across SQLite, DuckDB and in-memory storage.
- Server-thread packet interception for permission-controlled read-only inspection before normal claim interaction callbacks. Inspection respects block reach and does not load target chunks.

### Changed

- Inspector pages show at most five transactions, with navigation for older records.
- Hopper history shows a single source-to-destination route instead of independent generic container deposits/removals.
- Recheck inspection permission on clicks and page navigation; acknowledge canceled packet sequences and resynchronize predicted blocks/items.

The supplied audit database confirms the reported furnace entered the hopper at 1710,85,3872 and did not enter the full barrel at 1710,84,3872. No false barrel transaction was found. The presentation obscured the transfer endpoints.

## [0.4.0-alpha.5+1.21.1] - 2026-10-07

### Added

- Filter completion for online player names, time units, actions, radius and result limits.
- `transactions u:<player>` / `user:<player>` with time, radius, coordinates, WorldEdit selection and result limits. Existing coordinate and `player` forms remain supported.
- `p:` / `page:` pagination for older matching block and item records.
- Right-click container inspection for item history; left-click keeps block history.
- Accepted door, trapdoor, gate, lever and button state changes in block history.

### Fixed

- Guardian usage examples now use `/guardian`.
- Replace raw transaction IDs and cursor/slot dumps with colored, relative-time additions and removals, including clear hopper attribution.
- Resolve online player names to UUIDs for filtered lookups; report the result cap and dimension scope explicitly.
- Replace the corrupted lookup progress ellipsis with plain text.
- Balance placement capture frames on early returns and exceptions from modded placement callbacks.

Opening a container without moving items is not an item transaction. Missing past interaction events cannot be reconstructed. Hopper recording remains opt-in.

## [0.4.0-alpha.4+1.21.1] - 2026-10-07

### Added

- Opt-in block-to-block hopper push and pull logging on Fabric and NeoForge, with both inventories in one transaction.
- System attribution through `minecraft:hopper`, separate from player history.
- Item identity and count conservation checks, including persistent Data Components, before accepting a transfer record.
- `logging.automatedContainerTransfers` and hopper submission/failure/backpressure counters.
- Tests for balanced transfers, failed/no-op attempts, topology changes, component mismatches, system queries, retry deduplication, and schema-4 upgrade.

### Changed

- Upgrade storage to schema 5 for system item actors and the new action kind. Existing block and item payload formats remain unchanged.
- Retain both double-chest positions in hopper transaction context.
- Skip sealed loot containers, unloaded neighbours, and unsupported inventories. Snapshot capture does not generate loot or load additional chunks.

Hopper logging defaults to false while broader load testing remains pending. This slice observes block-container inventories around the full transfer attempt, including NeoForge's capability fast path. Entity inventories, loose item pickup, unrelated capability storage, crafting, and container rollback remain outside this checkpoint.

## [0.4.0-alpha.3+1.21.1] - 2026-10-07

### Added

- Player inventory-screen clicks and cursor returns when the crafting area is empty, including armor and offhand slots.
- `CREATIVE_SET` transactions around accepted server-side writes to player inventory slots, including component-only replacements.
- Tests using Minecraft inventory-menu classes for logical slot mapping, immutable captures, crafting exclusions, and creative changes.
- Schema-3 upgrade and creative-action persistence checks on SQLite and DuckDB.

### Changed

- Share player inventory and cursor snapshot code across block menus, inventory screens, and standalone actions.
- Skip crafting/result clicks, occupied crafting areas, and extended or replaced inventory-menu layouts rather than persist incomplete transactions.
- Upgrade databases to schema 4 to guard the new creative action name against older readers. Payload formats and block history remain unchanged.

Creative packets that only spawn a dropped item are outside this checkpoint. Player-driven gameplay acceptance, crafting correlation, automated transfers, and container rollback remain pending.

## [0.4.0-alpha.2+1.21.1] - 2026-10-07

### Added

- Correlated close-time cursor returns from supported block-container menus.
- Standalone Q/Ctrl-Q drops and offhand swaps, with player inventory lookup through `/guardian transactions player <name-or-uuid>`.
- A per-player action scope that prevents nested close/drop hooks from recording an action twice and releases safely on exceptions.
- Tests for close/drop/swap correlation, scope cleanup, player identity, actor-name queries, and schema-2 upgrades on SQLite and DuckDB.

### Changed

- Chain menu capture with other mods through MixinExtras wrappers.
- Require changed-slot owners to match the transaction's player or declared container context.
- Upgrade storage to schema 3 so older readers reject the new action kinds safely. Existing block and item payloads remain unchanged.

Gameplay acceptance is still pending on both loaders. Automated transfers, other player-inventory menu/creative packets, unsupported menus, and container rollback remain outside this checkpoint.

## [0.4.0-alpha.1+1.21.1] - 2026-10-07

### Added

- Immutable item snapshots using Minecraft's registry-aware item codec, including persistent Data Components and explicit default-component removals.
- One transaction ID for all changed block-container slots, player inventory slots, and cursor contents from an accepted menu click.
- Shared Fabric and NeoForge capture hooks for block-backed container menus, including the two halves of a double chest.
- Atomic SQLite and DuckDB transaction persistence, retry deduplication, and location-based queries.
- `/guardian transactions <x> <y> <z>` using the existing lookup permission.
- A live `logging.containerTransactions` switch and container capture counters in `/guardian status`.
- Tests for component round trips, cancelled/no-op correlation, immutable snapshots, mixed-batch rollback, retries, and migration from schema 1.

### Changed

- Migrated databases to schema 2 while preserving existing block history and payload formats.
- Bounded item and transaction encodings; unsupported transient component patches are reported as capture failures.

This first Step 4 slice captures accepted clicks in supported block-container menus. It does not yet log close-time cursor returns, automated inventory transfers, ender chests, entity inventories, crafting menus, or standalone inventory/drop packets. Container rollback is not enabled. Player-driven acceptance remains required on both loaders.

## [0.3.0-alpha.5+1.21.1] - 2026-10-07

### Added

- A dedicated-server NeoForge 1.21.1 artifact with lifecycle hooks, inspector events, block capture, and NeoForge permission nodes.
- A flat Guardian banner using the approved shield and wordmark style.
- NeoForge release artifacts in the mc-publish workflow.

### Changed

- Switched Fabric and the optional WorldEdit adapter from Yarn to official Mojang mappings.
- Moved Minecraft adapters, configuration, commands, and rollback code into a source directory compiled by both loaders.
- Bundled the shared core and JDBC drivers in each loader artifact while keeping Fzzy Config external.
- Kept Gradle 9.8.0 and Fabric Loom 1.17.21; added ModDevGradle 2.0.148 for NeoForge.

## [0.3.0-alpha.4+1.21.1] - 2026-10-07

### Changed

- Extracted the immutable block domain, SQLite/DuckDB persistence, buffered writer, bulk audit queue, command filter parsing, and rollback reconciliation into a loader-independent `common` module.
- Moved platform-neutral tests into `common` while keeping Minecraft NBT tests with the Fabric platform.
- Bundled the shared core directly into the Fabric runtime jar, so server installation still uses one core mod jar.

## [0.3.0-alpha.3+1.21.1] - 2026-10-07

### Added

- A lightweight 256×256 Guardian shield and rollback icon.
- Release publishing through mc-publish with separate destination selection.
- Development notes for the Fabric baseline and planned NeoForge migration.

### Changed

- Renamed ExProtect to Guardian, including mod IDs, packages, commands, permission nodes, configuration, and artifact names.
- Marked the Fabric core as server-only.
- Reworked the README around installation, commands, and current support.

### Fixed

- DuckDB lookup failures caused by unsupported label-based BLOB reads; reads now use column indices.
- Kotlin expression-body return warnings in storage append and shutdown.
- Deprecated WorldEdit exception constructors.

The imported Step 3 Fix 1 prototype was version `0.3.0-alpha.2+1.21.1`. Its original release date is not recorded here. Earlier staged work is described in `docs/PORTING_PLAN.md`.

[Unreleased]: https://github.com/BareMinimumStudios/guardian/compare/v0.5.0...HEAD
[0.5.0]: https://github.com/BareMinimumStudios/guardian/compare/v0.4.3...v0.5.0
[0.4.3]: https://github.com/BareMinimumStudios/guardian/compare/v0.4.2...v0.4.3
[0.4.2]: https://github.com/BareMinimumStudios/guardian/compare/v0.4.1...v0.4.2
[0.4.1]: https://github.com/BareMinimumStudios/guardian/compare/v0.4.0...v0.4.1
[0.4.0+1.21.1]: https://github.com/BareMinimumStudios/guardian/releases/tag/v0.4.0
