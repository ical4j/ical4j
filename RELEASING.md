# Releasing iCal4j

Releases are published to Maven Central by CI from the release tag, never from a local machine. The maintainer
prepares `master`, pushes the tag, and then reviews and publishes the draft release that CI creates.

## 1. Prepare

- `develop` is green, and the snapshot published from it has been tried where it matters.
- `make listApiChanges` (RevAPI) reports only the API changes you intend. `revApiOldVersion` in `gradle.properties`
  must be the previous release.
- For a **minor or major** release, mark the version on `develop` first, so `master` resolves to it:
  `make markNextVersion X.Y.0`. A patch release needs nothing; the patch number increments automatically.
- Check the security advisories this release fixes. Each needs its patched version set to the new version:

  ```bash
  gh api 'repos/ical4j/ical4j/security-advisories?state=draft' \
    --jq '.[] | [.ghsa_id, .summary, (.vulnerabilities[].patched_versions // "-")] | @tsv'
  ```

- Optional: give unlabelled PRs since the last release a label (`bug`, `enhancement`, `task`, `dependencies`,
  `security`), so they are grouped in the notes. PRs with a conventional title (`fix:`, `feat:`, `docs:` …) are labelled
  automatically when they merge.

## 2. Tag

1. Open a PR from `develop` to `master` and merge it.
2. On an up-to-date `master`:

   ```bash
   git checkout master && git pull
   make release
   ```

   `make release` runs axion-release's `verifyRelease`, then creates the `ical4j-X.Y.Z` tag and pushes it.

## 3. CI publishes

Pushing the tag starts the **Publish release** workflow (`.github/workflows/publish-release.yml`):

1. **Verify:** the tag is on `master`, and the Gradle version equals the tag's version. It warns if
   `revApiOldVersion` is not the previous release.
2. **Check:** `./gradlew check` on JDK 17 and JDK 21.
3. **Publish:** `./gradlew publishToMavenCentral` with the Central Portal and signing secrets. The deployment is
   released automatically (`SONATYPE_AUTOMATIC_RELEASE=true`).
4. **Release:** creates a **draft** GitHub release. Its notes are a Highlights section, collected from each PR's
   "Release notes" section, followed by GitHub's generated list of PRs grouped by label.

Watch it with `gh run watch`. The artifacts can take up to about 30 minutes to appear on Maven Central after the
publish job succeeds.

### If a job fails

- Re-run the failed jobs: `gh run rerun <run-id> --failed`. Or start the workflow again for the tag:
  `make publishRelease TAG=ical4j-X.Y.Z`. No release is created until the publish succeeds, so nothing needs
  cleaning up. If the release job runs again, it leaves an existing release alone.
- If the publish job failed *after* uploading, check the
  [Central Portal deployments](https://central.sonatype.com/publishing/deployments) before re-running. Central
  refuses a version that is already published.
- If CI can't publish at all, the fallback is to publish the tag locally:
  `git checkout ical4j-X.Y.Z && ./gradlew publishToMavenCentral`, with the credentials in
  `~/.gradle/gradle.properties`. Then create the release with `.github/scripts/release-notes.py` and
  `gh release create --draft`.

## 4. Publish

1. Review the draft release and edit the Highlights as needed. Call out behaviour changes, and link the
   advisories.
2. Publish the advisories this release fixes, after checking each one's affected and patched versions:

   ```bash
   gh api -X PATCH repos/ical4j/ical4j/security-advisories/GHSA-xxxx-xxxx-xxxx -f state=published
   ```

3. Publish the GitHub release.

## 5. Follow up on `develop`

- Open a PR that sets `revApiOldVersion` in `gradle.properties` to the new version.
- If `SECURITY.md` names supported versions by minor version, update it for a new minor release.
