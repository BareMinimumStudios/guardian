# Upload Guardian to Modrinth

Use **Actions → Modrinth upload → Run workflow** after pushing the release source.
Leave the release field blank to use the version in `gradle.properties`. The default **active** selection prepares eight jars across **1.21.1, 1.21.11, 26.1.2 and 26.2**.
Choose **all** for Minecraft and loader to prepare all 22 builds. For a retry, select one Minecraft version and loader.
The PowerShell wrapper uses the same default and accepts `-Minecraft all` or an exact version. Leave **dry_run** checked for the first run.
A stable version such as `0.4.1` publishes as **release**. Numbered `alpha`, `beta`
and `rc` versions remain prereleases; `rc` uses the platform's beta category.
The exact version must match every selected target profile and its dated changelog section.
Stable GitHub tags use the shared version, such as `v0.4.1`; each jar retains its Minecraft suffix.

In **Publish**, the **minecraft** selection applies to every destination. **active** builds both loaders for every active version. **all** also includes legacy ports. GitHub receives one release with all selected jars and the Fabric 1.21.1 WorldEdit adapter. CurseForge and Modrinth receive one file per Minecraft version and loader. Selecting all destinations reuses the same verified jars. Tag pushes publish the active set to GitHub only.

## Choose a destination, version and channel

For GitHub, CurseForge, or all three destinations, use **Actions → Publish → Run workflow**.
Choose **target** as GitHub, Modrinth, CurseForge, or **all**. The selected branch or tag
provides the source. Leave **release** blank to use its version, or enter the exact
Guardian version, such as `0.4.3`. Choose **channel** as **auto**, **release**, **beta**,
or **alpha**. The workflow checks that both choices match the source version before
building. A stable version like `0.4.3` uses **release**. To publish an older version,
select its branch or tag.

The standalone **Modrinth upload** workflow has the same version and channel controls,
with **all** available for both Minecraft versions and loaders.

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
