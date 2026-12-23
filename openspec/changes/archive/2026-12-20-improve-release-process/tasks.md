## 1. Release workflow

- [x] 1.1 Add `.github/workflows/publish-release.yml`:
  - Triggers: tag push `ical4j-*`, excluding `ical4j-*-pre`, plus `workflow_dispatch` with a `tag` input.
  - Concurrency: one group per tag, with `cancel-in-progress: false`.
  - Pin every action to a commit SHA.
  - Default permissions: `contents: read`.
- [x] 1.2 `verify` job:
  - Check out the tag with full history.
  - Fail if the tag isn't on `origin/master`.
  - Fail if `currentVersion` differs from the tag's version.
  - Warn when `revApiOldVersion` isn't the previous release.
  - Output the version and the previous tag.
- [x] 1.3 `test` job: matrix over JDK 17 and 21, running `./gradlew check`.
- [x] 1.4 `publish` job: needs `test`. Runs `./gradlew publishToMavenCentral --no-configuration-cache` with the Central Portal and signing secrets, as the snapshot job does.
- [x] 1.5 `release` job: needs `publish`, with `contents: write`. Builds the notes with the script and runs `gh release create <tag> --draft --verify-tag --notes-file`.
- [x] 1.6 Remove `.github/workflows/create-release.yml` and `.github/workflows/release.yml`. Confirmed no satellite repo calls `release.yml`.

## 2. Release notes

- [x] 2.1 Add `.github/scripts/release-notes.py`, standard library plus the `gh` CLI. It:
  - generates the categorised notes for the tag range
  - collects the non-empty "Release notes" sections of the PRs, with comments removed and `None`/`N/A` skipped
  - writes a Highlights section followed by the generated notes
- [x] 2.2 Add a Security category for the `security` label to `.github/release.yml`.
- [x] 2.3 Add `.github/workflows/label-pr.yml`:
  - Runs on push to `develop`, labelling the merged PRs of every commit in the push, with `pull-requests: write`. The first version used `pull_request_target`, which GitHub blocks on public repositories by default; see design D4.
  - No checkout; the title is never interpolated into the script.
  - Maps conventional prefixes to labels, adding labels only.
- [x] 2.4 Create the `security` label in the repository.
- [x] 2.5 Run the script locally against `ical4j-4.4.0..ical4j-4.5.0` and check the output.

## 3. API baseline

- [x] 3.1 Set `revApiOldVersion = 4.5.0` in `gradle.properties` and confirm `./gradlew revapi` passes. It does: no breaks against `ical4j-4.5.0.jar`.

## 4. Makefile, changelog and docs

- [x] 4.1 `Makefile` changes:
  - `-include .env`
  - replace `publish` with `publishRelease`, which dispatches the release workflow for `TAG`
  - remove `changelog`
- [x] 4.2 `CHANGELOG.md`: point to the GitHub releases for versions after the historical entries.
- [x] 4.3 Add `RELEASING.md` covering:
  - prepare, then tag
  - what CI does
  - review and publish the draft
  - publish the advisories
  - follow-up on `develop`: RevAPI baseline, next-version marker
  - retrying a failed publish, and the local fallback
- [x] 4.4 Update the Versioning and Release section of `AGENTS.md`.

## 5. Verification

- [x] 5.1 Lint the workflows. Parse the YAML, and run `actionlint` if available. The YAML parses and `openspec validate --strict` passes; `actionlint` was not run.
- [x] 5.2 Run `make check` without a `.env` file.
- [x] 5.3 After merge: on the 4.5.1 release, confirm each step. Done: run 50552267998 passed every job, the draft had 15 Highlights, and the labeller labelled #1026 `task` on merge:
  - `verify`, `test` and `publish` pass
  - the draft release is created after the publish, with Highlights
  - then archive this change
