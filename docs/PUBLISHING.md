# Prepare or publish Guardian

Choose **Actions → Prepare or publish → Run workflow**. Keep **prepare** selected to test and download the files without publishing. **Build and verify** also runs on branch pushes and pull requests. Pushing a tag alone does not publish.

| Choice | What happens |
| --- | --- |
| Destination | Prepare only, GitHub, Modrinth, CurseForge or all three |
| Minecraft | **active** builds 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4. Choose one version for a focused run. **all** includes legacy ports for 26 jars. |
| Loader | Both, Fabric or NeoForge for storefronts. GitHub receives both. |
| Channel | Defaults to **release**. Select the matching channel or **auto** for a numbered prerelease. |
| Release | Leave blank to use the checked-out version. Enter an exact version to guard against picking the wrong branch. |

One build supplies every selected destination. The GitHub download includes the separate WorldEdit adapter only when Minecraft 1.21.1 is selected. A single-version GitHub release uses a Minecraft suffix on the tag. Group releases share the Guardian version tag.

**Modrinth upload** remains available for checking remote duplicates and retrying a single legacy version. Leave **dry_run** checked to verify without uploading.

## Organization setup

- Keep the existing organization secret named `MODRINTH_TOKEN`. Allow the
  `BareMinimumStudios/guardian` repository to use it. Do not copy the token into source,
  a workflow input or a command argument.
- Modrinth defaults to the Guardian slug `guardians`. Set `MODRINTH_PROJECT_ID` or
  use the workflow's `project_id` input if Guardian's slug changes.
- CurseForge defaults to GuardianEx project `1834486`. The workflow accepts a
  repository variable override through `CURSEFORGE_PROJECT_ID` and requires
  `CURSEFORGE_TOKEN`.
- Guardian's Modrinth source URL must be `https://github.com/BareMinimumStudios/guardian`.
  The token needs permission to create versions on that project.

The workflow checks secret availability when it runs. Local preparation cannot
inspect or retrieve GitHub organization secrets.

## Check, then upload

1. Push the release source, including the workflows and scripts.
2. Run **Modrinth upload** with **dry_run** checked. It builds and tests both loaders,
   verifies runtime jars and hashes, checks the destination and lists pending uploads.
   Read the run's summary and download its prepared jars or upload plan if needed.
3. Run it again with **dry_run** unchecked to upload the checked versions through mc-publish.

The workflow uploads a separate version for each Minecraft/loader combination.
Fabric lists Fabric API, Fabric Language Kotlin and Fzzy Config as required;
NeoForge lists Kotlin for Forge and Fzzy Config. Java is 21 for 1.21.x and 25 for
26.x. Clients do not need Guardian. WorldEdit's separate GPL adapter is excluded
from the core project upload and remains Fabric 1.21.1 only.

Uploads do not approve the project or change its moderation status. Draft and
pending projects are checked normally; if Modrinth rejects an upload, the workflow
fails with the platform error. It does not bypass review or change project visibility.

## Run from PowerShell

With GitHub CLI installed and signed in, use the wrapper from the repository root:

```powershell
.\scripts\publish-modrinth.ps1
.\scripts\publish-modrinth.ps1 -Upload
```

The first command dispatches a dry run. `-Upload` enables uploads. Add `-Ref branch-name`
when the release source is on a different pushed branch, or `-ProjectId guardian-project-id`
to override the project variable. The wrapper passes no Modrinth token; Actions uses
the existing organization secret.

## Retry a partial upload

Run the workflow again for the same release. Versions with matching bytes, loader,
Minecraft target and required dependencies are skipped. A matching version number
with different files or metadata is refused; existing versions are not replaced or
deleted. Select one Minecraft version and/or loader to limit a retry.

If a network error occurs after Modrinth accepted a file, rerunning preflight checks
the remote result before another upload. The workflow serializes Modrinth runs and
uploads one file at a time. Two Minecraft targets may build on separate runners.

## Local artifact preparation

After building the selected target, Python 3.11+ can prepare it without credentials:

```text
python scripts/prepare_modrinth.py prepare --minecraft 1.21.1
python scripts/prepare_modrinth.py verify --minecraft 1.21.1
```

These commands validate and copy core runtime jars into `build/modrinth`, write their
hash manifests, bind the release notes to their hashes and extract the dated notes. They do not build or upload files.
`preflight` performs read-only Modrinth checks using `MODRINTH_TOKEN` from the environment;
only the mc-publish workflow step performs uploads.

## Build resource limits

Both Gradle projects use at most two workers and disable parallel project execution.
The Kotlin compiler runs inside Gradle's existing 4 GB heap instead of starting another
large compiler process. CI preserves Gradle dependency caches and runs one full build;
the regular Build workflow repeats that same task graph once to verify configuration-cache reuse.
The full build includes the optional WorldEdit adapter, so it does not need another build step.

Publishing still verifies every runtime jar, loader, Minecraft version, dependency and file hash.
These resource limits do not skip tests or weaken recovery checks. Use a stable version only
after the release's functional and recovery validation is complete.

Use one dated [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) entry per Guardian release, for example `## [0.4.1] - 2026-11-27`. All publishing jobs use that entry.
