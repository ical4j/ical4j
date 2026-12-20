## Why

An `ical4j` release ends with the maintainer running `make publish` on their own machine. That step needs Central Portal credentials and the signing key on the laptop, and it publishes whatever is in the local working tree. Nothing checks that the tree matches the tag. The steps around it have also drifted:

- **Release notes:** the 4.5.0 notes list every PR under "Other changes". Merged PRs carry no labels, so the categories in `.github/release.yml` never apply. The "Release notes" section that the PR template asks contributors to fill in is never read.
- **API baseline:** RevAPI still compares against 4.1.1 (`revApiOldVersion`), four minor releases back. API breaks introduced since then are hidden among about 990 breaks already accepted against that baseline.
- **Changelog and Makefile:** `CHANGELOG.md` was last updated at 1.0-beta5. `make changelog` would overwrite it with a raw commit log. The `Makefile` fails outright without a `.env` file.
- **No written process:** the release steps, including publishing the security advisories a release fixes, are not written down. GHSA-64gr is waiting on 4.5.1, the first release that would use the new process.

The CI secrets that snapshot publishing already uses (`CENTRAL_PORTAL_*`, `GPG_SIGNING_*`) are enough to publish releases from CI as well.

## What Changes

- **Publish from CI.** A new tag-triggered workflow, `publish-release.yml`, replaces `create-release.yml` and the reusable `release.yml`. When a release tag (`ical4j-X.Y.Z`, not `-pre`) is pushed, it:
  1. Checks that the tag is on `master` and that the Gradle version matches the tag.
  2. Runs `./gradlew check` on JDK 17 and 21.
  3. Publishes to Maven Central.
  4. Only after that publish succeeds, creates a **draft** GitHub release with the generated notes.

  It can be re-run for an existing tag with `workflow_dispatch`.
- **Pinned actions.** The new workflow pins every action to a commit SHA. It declares minimal permissions for each job: `contents: read`, plus `contents: write` only for the job that creates the release. The third-party `softprops/action-gh-release` is replaced by the `gh` CLI.
- **Labels from PR titles.** A new `label-pr.yml` workflow labels each PR from its conventional title prefix when it merges into `develop`:
  - `fix:` → `bug`
  - `feat:` → `enhancement`
  - `build:`, `ci:`, `docs:`, `test:`, `refactor:`, `chore:` → `task`
  - `deps:` → `dependencies`
  - `security:` → `security`

  The categories in `.github/release.yml` then group the generated notes. A new "Security" category is added.
- **Contributor release notes.** A script, `.github/scripts/release-notes.py`, collects the non-empty "Release notes" sections of the PRs in the release. It puts them ahead of the generated PR list in the draft release.
- **API baseline.** `revApiOldVersion` moves to `4.5.0`; develop has no API breaks against it. The release workflow warns when the baseline does not match the previous release. `RELEASING.md` includes rolling the baseline forward after each release.
- **`make publish` removed.** It becomes `make publishRelease TAG=…`, which dispatches the CI workflow. This is **BREAKING** for the maintainer's habits only; there is no effect on the library.
- **Makefile and changelog.** `make changelog` is removed. `CHANGELOG.md` becomes a pointer to the GitHub releases, which are the changelog. The `Makefile` uses `-include .env`, so it works without one.
- **Written checklist.** A new `RELEASING.md` covers:
  - preparing the `develop` → `master` PR
  - tagging
  - what CI does
  - reviewing and publishing the draft release
  - publishing the advisories fixed in the release
  - follow-up on `develop`: RevAPI baseline, next-version marker

  `AGENTS.md` is updated to match.

## Capabilities

### New Capabilities

- `release-process`: how an `ical4j` release is verified, published to Maven Central and announced. Covers publishing from CI on a release tag, the checks before publishing, how release notes are put together, keeping the RevAPI baseline current, and the documented checklist.

### Modified Capabilities

None. `build-publishing` governs the publishing *mechanism* across the ecosystem (the vanniktech plugin, Central Portal, POM metadata). That mechanism is unchanged; this change governs *when and where* `ical4j` invokes it.

## Impact

- **Workflows:**
  - Added: `.github/workflows/publish-release.yml` and `.github/workflows/label-pr.yml`.
  - Removed: `create-release.yml` and `release.yml`. No satellite repo calls `release.yml`; they call only `test.yml`, which is unchanged.
- **Release notes config:** `.github/release.yml` gains a Security category.
- **New files:** `.github/scripts/release-notes.py` and `RELEASING.md`.
- **Changed files:** `Makefile`, `CHANGELOG.md`, `AGENTS.md`, `gradle.properties` (`revApiOldVersion`).
- **Repository settings:**
  - A `security` label is created.
  - The existing repo secrets are used by the release workflow. No new secrets are needed.
- **Library:** no change to library code, the published artifact or the POM.
