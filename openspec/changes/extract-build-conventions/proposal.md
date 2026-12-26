## Why

The nine Gradle repos in the iCal4j ecosystem maintain nine near-identical copies of the same build configuration. Diffing `ical4j-vcard/build.gradle` against `ical4j-extensions/build.gradle` shows the substantive differences are only: description, dependencies, group, SCM URL, axion tag prefix, licence URL and revapi baseline. Everything else — the Java compatibility settings, javadoc options, JaCoCo setup, JUnit/Spock test wiring, bnd manifest attributes, the `scmVersion` block, the `mavenPublishing` block — is duplicated prose.

Volume is not the real cost; **drift** is. Because the copies are independent, they have diverged:

| | axion | revapi | bnd | Gradle wrapper |
|---|---|---|---|---|
| `ical4j` | 1.21.1 | 2.5.0 | 7.2.3 | 8.5 |
| `ical4j-vcard` | 1.20.1 | 1.7.0 | 7.1.0 | 8.5 |
| `ical4j-extensions` | 1.20.1 | 1.7.0 | 7.1.0 | 8.5 |
| `ical4j-serializer` | 1.20.1 | – | 7.1.0 | 8.5 |
| `ical4j-template` | 1.20.1 | – | – ¹ | 9.2.1 |
| `ical4j-zoneinfo-outlook` | 1.20.1 | – | 7.1.0 | 9.1.0 |
| `ical4j-connector` | 1.20.1 | 1.7.0 | 7.1.0 | 8.5 |
| `ical4j-command` | 1.20.1 | – | – | 9.2.1 |
| `ical4j-integration` | 1.15.1 | – | 7.1.0 | 8.5 |

¹ `ical4j-template` declares `bndVersion=6.1.0` in `gradle.properties` but its bnd plugin line is commented out, so it publishes no OSGi manifest.

> **Survey basis (refreshed 2026-12-24).** Committed `develop` state of each repo, read from GitHub. The original 2026-07-21 survey predates `standardise-build-publishing`, which bumped vcard/extensions/serializer from Gradle 8.4 to 8.5 and moved several repos onto axion 1.20.1. The spread has narrowed but not closed: three wrapper versions, two bnd versions (and two repos with no bnd at all), axion 1.15.1–1.21.1, and revapi 1.7.0 vs 2.5.0.

The version catalogs have drifted the same way (Groovy 3.0.22/3.0.25, Spock 2.4-M4/2.4-M7, JUnit 5.10.2/5.14.1, Log4j 2.23.1 through 2.26.1). GitHub Actions usage has drifted too: `ical4j` and `ical4j-vcard` pin `gradle/actions/setup-gradle` to the v5.0.2 SHA, two workflows pin the older v4.0.0 SHA, `ical4j-command` uses the unpinned `@v4` tag, and six repos still call the deprecated `gradle/gradle-build-action@v2`. `standardise-build-publishing` showed what this costs: a security fix and a publishing migration each had to be applied by hand nine times, one repo at a time.

The CI half of the solution already exists and was abandoned mid-rollout. Six satellites (`ical4j-vcard`, `ical4j-extensions`, `ical4j-serializer`, `ical4j-template`, `ical4j-zoneinfo-outlook`, `ical4j-connector`) call `uses: ical4j/ical4j/.github/workflows/test.yml@develop`, a reusable workflow hosted here, from their `publish-snapshots.yml`. But `test.yml` is the only reusable workflow `ical4j` offers. Every other job body is still copied per repo, and release workflows have split three ways: `ical4j`, `ical4j-vcard` and `ical4j-integration` publish from a tag-triggered `publish-release.yml`, `ical4j-command` has its own `release.yml`, and the rest still carry the old `create-release.yml`. The pattern works; it was never finished.

## What Changes

- Create an `ical4j-build-logic` repository publishing four Gradle convention plugins: `ical4j.java-library-conventions`, `ical4j.publishing-conventions`, `ical4j.release-conventions`, `ical4j.revapi-conventions`.
- Derive per-repo variation from `rootProject.name` rather than parameterising it: the axion tag prefix becomes `"${rootProject.name}-"`. Every repo already follows this convention, including `ical4j-command`, whose root project is `ict` and whose tags are `ict-*`. The POM project `url` is `http://ical4j.github.io` in every repo, so it is a constant rather than a derived value.
- Parameterise the inputs that genuinely vary: `group` (the `org.mnode.ical4j` / `org.ical4j` split), the Java release target (11 vs 17), the SCM URL where it does not match the root project name, description, dependencies, and revapi baseline.
- Publish a shared version catalog as a TOML artifact, consumed via `settings.gradle`'s `versionCatalogs { from(…) }`, replacing nine independent catalogs.
- Converge the drifted versions as part of adoption: one Gradle wrapper version, one bnd, one axion, one revapi, one Groovy/Spock/Log4j/JUnit line.
- Finish the reusable-workflow rollout so all repos consume build, release and snapshot-publish workflows from a single source, with SHA-pinned actions.
- Migrate repos one at a time, piloting on `ical4j-zoneinfo-outlook`.

## Non-goals

- **Not a monorepo.** This change works entirely across separate repositories. It neither requires nor precludes a later merge; see design.md D6 for how the two relate.
- **No coordinate changes.** The `org.mnode.ical4j` / `org.ical4j` group split is preserved, not resolved.
- **No source changes.** Nothing under any repo's `src/` is touched.
- **No version-alignment of the published libraries themselves.** Each repo keeps its own release line and its own axion tag prefix.
- **The BouncyCastle buildscript force is explicitly out of scope for extraction.** It cannot be moved into a convention plugin (see the archived `2026-09-25-standardise-build-publishing` design.md D2), so it stays duplicated by necessity. Eight repos carry it; `ical4j-integration` does not.

## Dependencies

This change depended on `standardise-build-publishing`, which **completed and was archived on 2026-09-25**. All nine repos now publish via `com.vanniktech.maven.publish` 0.34.0 to the Central Portal. The converged configuration this change encodes is recorded in that change's design.md, under "Resulting uniform configuration".

## Cross-repository scope

As with `standardise-build-publishing`, this change is hosted in `ical4j` because it is the ecosystem coordination point, but the bulk of the work lands in eight sibling repos plus one new repository. Sibling work SHALL be tracked as tasks here and delivered as one PR per repo.

## Capabilities

### New Capabilities
- `build-conventions`: Requirements governing how shared build configuration is defined, distributed, versioned and consumed across ecosystem repositories.

### Modified Capabilities
<!-- None. -->

## Impact

- **Affected files**: `build.gradle`, `settings.gradle`, `gradle/libs.versions.toml`, `gradle/wrapper/*` and `.github/workflows/*` across nine repos; one new repository.
- **Expected reduction**: a satellite `build.gradle` goes from ~110–340 lines to roughly 10 — a `plugins {}` block, a description, and a `dependencies {}` block.
- **No public API impact**: no source changes, no coordinate changes, no dependency changes visible to consumers.
- **New coupling — this is the central trade-off.** Nine repos gain a shared dependency. A defective `build-logic` release can break every build at once, where today a mistake is contained to one repo. Mitigated by pinned versions (never dynamic), staged adoption, and the pilot repo absorbing each new release first (design.md D5).
- **Rollout tax**: with separate repos, changing shared config means publishing `build-logic` and opening nine PRs. Renovate or Dependabot can automate the bumps. This tax is the honest price of not merging repos, and is the clearest concrete argument a future monorepo decision would weigh.
- **Risk — behaviour change during convergence**: applying `java-library-conventions` to `ical4j-template` or `ical4j-command`, which have no bnd today, adds an OSGi manifest that was never there before. Moving any repo across a Gradle major (8.x → 9.x) can change build behaviour or fail the build. Each repo's convergence is a separate reviewable step, not bundled into its convention-plugin adoption.
- **Risk — `ical4j` core is not a typical consumer**: it has feature variants, Error Prone/NullAway, a Groovy 6 compatibility check, and a bespoke `timezoneIndependenceTest` task, and an open PR (#1039) would make it multi-module. It adopts the conventions and keeps its extras locally (design.md D4). If that proves awkward, core stays unmigrated and the change still delivers most of its value.
