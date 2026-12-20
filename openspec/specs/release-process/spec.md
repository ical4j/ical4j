# Release process

## Purpose

Governs how an `ical4j` release is verified, published to Maven Central and announced:
- publishing from CI when a release tag is pushed
- the checks that must pass before anything is published
- how the categorised release notes are put together
- keeping the RevAPI baseline current
- the `RELEASING.md` checklist

The publishing *mechanism*, which is the vanniktech plugin targeting the Central Portal, is governed by `build-publishing`.
Established by the `improve-release-process` change.

## Requirements

### Requirement: Releases SHALL be published to Maven Central by CI from the release tag

An `ical4j` release SHALL be published to Maven Central by a GitHub Actions workflow triggered by pushing the release tag, building the tagged commit. Release artifacts SHALL NOT be published from a developer machine as part of the normal process.

#### Scenario: Pushing a release tag publishes it

- **WHEN** a tag matching `ical4j-X.Y.Z` (and not ending in `-pre`) is pushed
- **THEN** the release workflow MUST run `publishToMavenCentral` on the tagged commit with the Central Portal and signing secrets
- **AND** the published version MUST equal `X.Y.Z`

#### Scenario: A pre-release marker tag does not publish

- **WHEN** a tag matching `ical4j-*-pre` is pushed
- **THEN** the release workflow MUST NOT run

#### Scenario: A failed publish can be retried without re-tagging

- **WHEN** the release workflow is dispatched manually with an existing release tag
- **THEN** it MUST run the same verification, test, publish and release jobs for that tag

#### Scenario: The Makefile does not publish locally

- **WHEN** the `Makefile` is inspected
- **THEN** no target MUST invoke `publishToMavenCentral` directly
- **AND** the target that publishes a release MUST dispatch the release workflow

### Requirement: Nothing SHALL be published unless the release is verified

Before publishing, the release workflow SHALL verify the tag's provenance and version and SHALL run the full check suite on every supported JDK. Publishing SHALL depend on all of these succeeding.

#### Scenario: Tag not on master

- **WHEN** the tagged commit is not an ancestor of `master`
- **THEN** the workflow MUST fail before any test or publish job runs

#### Scenario: Version mismatch

- **WHEN** the version Gradle derives for the tagged commit differs from the version in the tag name
- **THEN** the workflow MUST fail before any test or publish job runs

#### Scenario: A check fails on one JDK

- **WHEN** `./gradlew check` fails on JDK 17 or on JDK 21
- **THEN** the publish job MUST NOT run

### Requirement: The GitHub release SHALL follow a successful publish and start as a draft

The GitHub release for a tag SHALL be created only after the publish job succeeds, and SHALL be created as a draft for the maintainer to review and publish.

#### Scenario: Publish fails

- **WHEN** the publish job fails
- **THEN** no GitHub release MUST be created for the tag

#### Scenario: Publish succeeds

- **WHEN** the publish job succeeds
- **THEN** a draft GitHub release named after the tag MUST be created
- **AND** it MUST NOT be marked as published until the maintainer publishes it

### Requirement: Release notes SHALL be categorised and include contributor release notes

Release notes SHALL be generated from the pull requests merged since the previous release, grouped by label, and SHALL include the text each pull request gives under its "Release notes" heading.

#### Scenario: Pull requests are labelled from conventional titles

- **WHEN** a pull request is merged into `develop` with a title starting `fix`, `feat`, `deps`, `security`, or one of `build`, `ci`, `docs`, `test`, `refactor`, `perf`, `chore` (optionally with a scope and `!`, followed by `:`)
- **THEN** it MUST receive the label `bug`, `enhancement`, `dependencies`, `security` or `task` respectively
- **AND** existing labels MUST NOT be removed
- **AND** the labelling job MUST NOT check out or execute code from the pull request

#### Scenario: Categories in the generated notes

- **WHEN** release notes are generated
- **THEN** pull requests MUST be grouped under the categories in `.github/release.yml`, which MUST include a Security category for the `security` label

#### Scenario: Contributor release notes are collected

- **WHEN** a pull request in the release has a non-empty "Release notes" section that is not `None` or `N/A`
- **THEN** that text MUST appear in the release's notes with a reference to the pull request
- **AND** template comments MUST NOT appear

#### Scenario: Range of the notes

- **WHEN** notes are generated for tag `ical4j-X.Y.Z`
- **THEN** they MUST cover pull requests since the nearest earlier release tag reachable from it, excluding `-pre` tags

### Requirement: API compatibility SHALL be checked against the previous release

The RevAPI baseline (`revApiOldVersion`) SHALL be the most recent published release, so that `revapi` reports the API changes made since that release.

#### Scenario: Baseline after this change

- **WHEN** `gradle.properties` is inspected after this change is applied
- **THEN** `revApiOldVersion` MUST be `4.5.0`

#### Scenario: Stale baseline at release time

- **WHEN** the release workflow runs for a tag and `revApiOldVersion` is not the version of the previous release tag
- **THEN** the workflow MUST emit a warning naming both versions

### Requirement: The release process SHALL be documented

The repository SHALL contain a `RELEASING.md` checklist describing the release from preparation to follow-up, and SHALL NOT contain a changelog that contradicts the published releases.

#### Scenario: Checklist contents

- **WHEN** `RELEASING.md` is read
- **THEN** it MUST describe merging `develop` into `master`, creating the tag, what the release workflow does, reviewing and publishing the draft release, publishing the security advisories fixed in the release, and rolling `revApiOldVersion` forward on `develop`
- **AND** it MUST describe how to retry a failed publish

#### Scenario: Changelog points to releases

- **WHEN** `CHANGELOG.md` is read
- **THEN** it MUST direct readers to the GitHub releases for versions after the historical entries it contains

#### Scenario: Makefile works without a .env file

- **WHEN** `make check` is run in a checkout with no `.env` file
- **THEN** make MUST NOT fail because `.env` is missing

