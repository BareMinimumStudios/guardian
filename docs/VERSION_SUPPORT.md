# Minecraft version support

**Regular releases** target 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4 on Fabric and NeoForge.
Versions 1.21.4 through 1.21.10 are legacy ports. Select a specific version or **all** in the Modrinth workflow to build them.
The 1.21.1 baseline is retained; newer ports remain experimental. Check the download
page for uploaded files. Passing automated checks does not mean final release acceptance.

Guardian targets the Minecraft versions listed below. Each version has separate Fabric
and NeoForge builds. The 1.21.1 baseline is retained alongside the newer ports.

| Minecraft | Fabric | NeoForge | Java |
| --- | --- | --- | --- |
| 1.21.1 | 0.5.0, pack acceptance pending | 0.5.0, pack acceptance pending | 21 |
| 1.21.4 | Experimental; acceptance pending | Experimental; acceptance pending | 21 |
| 1.21.5 | Experimental; acceptance pending | Experimental; acceptance pending | 21 |
| 1.21.6 | Experimental; acceptance pending | Experimental (NeoForge beta); acceptance pending | 21 |
| 1.21.7 | Experimental; acceptance pending | Experimental (NeoForge beta); acceptance pending | 21 |
| 1.21.8 | Experimental; acceptance pending | Experimental; acceptance pending | 21 |
| 1.21.9 | Experimental; acceptance pending | Experimental (NeoForge beta); acceptance pending | 21 |
| 1.21.10 | Experimental; acceptance pending | Experimental; acceptance pending | 21 |
| 1.21.11 | Experimental; acceptance pending | Experimental; acceptance pending | 21 |
| 26.1.2 | Experimental; acceptance pending | Experimental; acceptance pending | 25 |
| 26.2 | Experimental; acceptance pending | Experimental; acceptance pending | 25 |
| 26.3 | Experimental; acceptance pending | Experimental; acceptance pending | 25 |
| 26.4 | Experimental; acceptance pending | Experimental; acceptance pending | 25 |

The [machine-readable matrix](../gradle/minecraft-targets.json) records each target's build
profile, Mojang release manifest and validation evidence. Each jar is checked for its exact
Minecraft version and loader.

## Porting gates

Each Minecraft/loader pair needs dependency resolution, compilation, packaged metadata checks
and isolated server checks before being marked available. Native checks cover capture hooks,
inspection, transactions, command/whisper permissions, saved rollback and interruption recovery.
An executable that starts successfully has not necessarily verified its capture hooks.

Minecraft 26.x requires Java 25 and an unobfuscated build pipeline. Earlier 1.21.x targets use
Java 21 and official Mojang mappings. The wrapper is Gradle 9.9.4.
The isolated `ports/` build covers every newer target in the table on both loaders.
For 26.3 and 26.4 the automated loader suites and archive checks passed locally. NeoForge
also ran the 26.4 command permission regression test. The dedicated-server probes and
connected-client recovery scenarios below have not yet been repeated for these two versions.

Earlier targets through 26.2 passed dedicated-server hook and inventory probes. Those probes force the
native mixin target classes to load and check guarded inventory ownership and saved-image
readback. They do not verify every capture path, permissions provider or interruption scenario.
Selected native block/item rollback and targeted recovery scenarios now pass; see
[the validation scope](PORT_VALIDATION.md). Connected-client, provider/modpack and broader
interruption-boundary acceptance remain pending.
The existing 1.21.1 build remains separate from these experiments.

The platform-neutral domain/storage/queue/recovery code should stay shared. Minecraft hooks,
serialization and inventory/save adapters need version-specific compatibility checks. Old item
components and block-entity payloads must not be assumed safe to restore across game upgrades.
Preserve history and fail closed on incompatible recovery data until migration is verified.

The optional GPL WorldEdit adapter remains separate and Fabric-only. Its newer-version support
requires matching WorldEdit builds and separate checks; core port status does not enable it.

The upload workflow can prepare all listed targets. Use only the jar matching the exact
server version and loader, and back up before installing a testing build. Existing saves
and recovery payloads must not be treated as interchangeable across Minecraft versions.

Sources: [Fabric 26.1 tooling changes](https://fabricmc.net/2026/03/14/261.html),
[Fabric 26.2 tooling notes](https://fabricmc.net/2026/06/15/262.html),
[Cloche targets](https://github.com/terrarium-earth/cloche).

The 1.21.9 experiment uses the published NeoForge 21.9.16-beta build. Its loader
channel remains beta; passing Guardian checks does not change that status.

The 1.21.5 inventory adapter owns its native 41 slots. It refuses player body equipment
that has no persistent inventory address in that version, before detaching any backing state.

Optional OPAC structure protection requires a matching OPAC 0.33.0 build. Keep that feature disabled where none is published. See [setup and limits](STRUCTURE_CLAIMS.md).
