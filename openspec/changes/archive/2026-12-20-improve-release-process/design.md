## Context

Today a release goes like this:

1. A PR merges `develop` into `master` (4.5.0 was #982).
2. On `master`, `make release` runs `./gradlew release`. axion-release runs `verifyRelease`, then creates and pushes the `ical4j-X.Y.Z` tag.
3. The tag triggers `create-release.yml`. That calls the reusable `release.yml`, which uses `softprops/action-gh-release@v2` (not pinned) to publish a GitHub release with generated notes.
4. The maintainer runs `make publish` (`./gradlew publishToMavenCentral`) locally, with Central Portal credentials and the signing key held on the laptop.
5. When a minor version starts, `make markNextVersion` pushes an `ical4j-X.Y.0-pre` tag on `develop`. That tag is excluded from the release trigger.

Snapshot publishing already runs in CI. `publish-snapshots.yml` publishes on every push to `develop`, using the repo secrets `CENTRAL_PORTAL_USERNAME`, `CENTRAL_PORTAL_PASSWORD`, `GPG_SIGNING_KEY` and `GPG_SIGNING_PASSWORD`. `gradle.properties` sets `SONATYPE_AUTOMATIC_RELEASE=true`. So `publishToMavenCentral` with a non-SNAPSHOT version uploads, validates and releases the deployment.

The version is derived by axion-release with `versionWithBranch`. When the checkout is on a release tag, the version is the tag's version with no branch suffix.

## Goals / Non-Goals

**Goals:**

- Release artifacts are built and published by CI from the tagged commit, never from a developer machine.
- Nothing is published unless the tag is on `master`, the version matches the tag, and `check` passes on every supported JDK.
- The GitHub release is created only after Maven Central has the artifacts. The notes arrive as a draft, categorised, and include what contributors wrote under "Release notes".
- API compatibility is checked against the most recent release.
- The process is written down, including the security advisory step.

**Non-Goals:**

- **Changing the publishing mechanism.** That stays the vanniktech plugin with the Central Portal (`build-publishing` spec) and the same `publishToMavenCentral` task.
- **Satellite repos.** Their release flow is unchanged here, and `test.yml` (which they call at `@develop`) is not modified. The `extract-build-conventions` change is where shared release conventions belong.
- **Automating commits to `develop` after a release,** such as bumping the baseline. `develop` is protected by the merge queue, so these stay as checklist steps.
- **Publishing security advisories from CI.** `GITHUB_TOKEN` cannot manage repository advisories, and publishing them is a deliberate maintainer action.
- **Tagging from CI.** `make release` still creates the tag locally, through axion's `verifyRelease` checks.

## Decisions

### D1: One tag-triggered workflow with ordered jobs

`publish-release.yml` runs on `push: tags: ['ical4j-*', '!ical4j-*-pre']` and on `workflow_dispatch` with a `tag` input. It has four jobs, in order:

1. **`verify`**
   - Checks out the tag with full history.
   - Fails unless the tagged commit is an ancestor of `origin/master`.
   - Fails unless `./gradlew -q currentVersion` reports the tag's version.
   - Warns (an annotation, not a failure) when `revApiOldVersion` is not the previous release.
   - Outputs the version and the previous release tag.
2. **`test`**: matrix JDK 17 and 21, `./gradlew check`.
3. **`publish`**: needs `test`. Runs `./gradlew publishToMavenCentral --no-configuration-cache` with the same secrets and flags as the snapshot job.
4. **`release`**: needs `publish`. Builds the notes and runs `gh release create --draft`.

*Alternative considered:* keep the reusable `release.yml` and add a publish job beside it. Rejected: the release would then be created before, or in parallel with, a publish that can still fail. That is the current failure mode: a release page with no artifacts.

*Why not reuse `test.yml`:* it runs `check -x test`, so it skips the tests, and satellite repos depend on its current behaviour. The release workflow runs the full `check` itself.

**Concurrency:** grouped per tag with `cancel-in-progress: false`, so re-dispatching a tag never cancels a publish that is already running.

### D2: The GitHub release is a draft

The workflow creates the release as a draft. The maintainer reviews the harvested notes, which are free text from contributors, and publishes it.

- That review is the natural point to also publish the advisories, so the release, the artifacts and the advisories go public together.
- Publishing a draft does not re-trigger anything, because the workflow triggers on the tag push, not on `release` events.

*Alternative:* publish the release immediately, as now. Rejected: the notes now include contributor-written text, and a published release notifies watchers straight away.

### D3: Release notes are GitHub's generated notes, plus a prefix built from the PR template

`.github/scripts/release-notes.py`, run with the Python on the runner, standard library only:

1. Calls `gh api repos/{repo}/releases/generate-notes` with `tag_name` and `previous_tag_name`. This produces the categorised PR list, using `.github/release.yml`.
2. Extracts the PR numbers from that list.
3. For each PR, reads its body with `gh api` and takes the text under `## Release notes`, up to the next `## ` heading, with HTML comments removed. The section is skipped if it is empty or says `None` or `N/A`.
4. Writes the notes: a `## Highlights` section of `- <text> (#N)` items, then the generated notes.

The previous release tag is the nearest `ical4j-*` tag that is not `-pre` and is reachable from the tag's parent:

```
git describe --tags --abbrev=0 --match 'ical4j-*' --exclude '*-pre' <tag>^
```

*Alternative:* a third-party release-notes action, such as release-drafter. Rejected: it adds a dependency with write access and its own configuration format. The `gh` CLI and about 80 lines of Python do the job and are easy to audit.

### D4: Labels come from conventional PR titles

`label-pr.yml` runs on **push to `develop`**, so it labels each PR as it merges. For every commit in the push, it looks up the merged PRs with `GET /repos/{repo}/commits/{sha}/pulls`; a merge queue push can carry several. It labels each PR from its final title. The job has `pull-requests: write` and **checks out no code**. The title is read from the API into a shell variable and never interpolated into the script, to avoid script injection.

The prefix is matched case-insensitively, optionally followed by a scope (`fix(parser):`) and `!`:

| Prefix | Label |
|---|---|
| `fix` | `bug` |
| `feat` | `enhancement` |
| `deps` | `dependencies` |
| `security` | `security` |
| `build`, `ci`, `docs`, `test`, `refactor`, `perf`, `chore` | `task` |

The workflow only adds labels; it never removes one, so labels applied by hand are kept. Titles without a prefix stay unlabelled and fall into "Other changes".

*Alternative considered:* label on `pull_request_target` when a PR is opened or retitled. This was the first version, but it failed to start on every PR: GitHub restricts `pull_request_target` on public repositories unless a repository Actions policy allows it, and loosening that policy would apply to every workflow. A fork's `pull_request` run gets a read-only token, so it can't label. Labelling at merge time runs in the repository's own context, needs no policy change, and uses the title the PR was merged with. The cost is that open PRs are unlabelled until they merge, which the release notes don't need.

### D5: The RevAPI baseline is set by hand and checked by the workflow

`revApiOldVersion` becomes `4.5.0`. On today's `develop`, RevAPI reports no breaks against 4.5.0.

The existing `acceptedBreaks` entries are keyed by old baseline versions. They become inert, but stay for history.

`RELEASING.md` includes rolling the baseline to the new release after each release. The `verify` job's warning catches a release where that step was missed.

### D6: The Makefile and CHANGELOG

- `include .env` becomes `-include .env`.
- `publish` is replaced by `publishRelease`, which runs `gh workflow run publish-release.yml -f tag=$(TAG)`. This re-runs CI for a tag rather than publishing locally.
- The `changelog` target is removed.
- `CHANGELOG.md` keeps its historical 1.0-beta entries, under a header that points to the GitHub releases for every later version.

## Risks / Trade-offs

- **[A Gradle plugin download fails in CI and the publish job fails]** This has happened repeatedly with vanniktech 0.34.0. → `setup-gradle` caching reduces it. Re-running the failed jobs, or `make publishRelease`, retries without re-tagging. The release is still a draft, and the publish step is idempotent per version: Central rejects a duplicate version rather than overwriting it.
- **[Partial publish: the upload succeeds but the automatic release fails on the Central side]** → `RELEASING.md` says to check the Central Portal deployments page before re-running.
- **[Release secrets are available to every workflow on the repo]** That is already true for snapshots. → Open question: move the secrets to a protected `release` environment with a required reviewer.
- **[A PR title is crafted to inject shell]** → The labeller has no checkout step and uses `GITHUB_TOKEN` only to add labels. The title is only matched with `sed` and never evaluated.
- **[A contributor's "Release notes" text is wrong or inappropriate]** → The release is a draft, and the maintainer edits it before publishing.
- **[The first real run is the 4.5.1 release]** → Before merging, dry-run the workflow on a fork with a throwaway tag, with the publish job skipped there because the secrets are absent. `verify`, `test` and the notes generation can then be tested.

## Migration Plan

1. Merge this change to `develop`. The release workflow runs from the tagged commit, so it takes effect only for tags on commits that contain it. 4.5.1 will be the first.
2. Create the `security` label.
3. For 4.5.1, follow `RELEASING.md`. If the CI publish fails in a way a re-run cannot fix, the fallback is to check out the tag and run `./gradlew publishToMavenCentral` locally, as before. That fallback is documented as an exception.
4. Rollback: revert the commit. The old `create-release.yml` flow plus a local publish is restored.

## Open Questions

- Should the release secrets move to a GitHub `release` environment with required reviewers? It's cheap to add, but it adds an approval click to each release, and snapshots would need the secrets elsewhere.
- Should old PR titles be relabelled retroactively, so the 4.5.1 notes (covering PRs merged before the labeller existed) are categorised? There are about 30 PRs since 4.5.0; a one-off `gh` loop can apply the same mapping.
