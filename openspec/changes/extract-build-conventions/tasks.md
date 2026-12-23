## 0. Preconditions

- [x] 0.1 `standardise-build-publishing` complete: all nine repos on `com.vanniktech.maven.publish` targeting the Central Portal. **DONE 2026-09-25 (archived as `2026-09-25-standardise-build-publishing`).**
- [ ] 0.2 Resolve design.md open questions (licence URL settled 2026-12-24 as `ical4j/ical4j/master/LICENSE.txt`, design.md D8): target Gradle wrapper version, maintenance-branch axion config (`ical4j`, `ical4j-vcard`, `ical4j-command`), multi-module application point
- [x] 0.3 Record the converged publishing configuration produced by `standardise-build-publishing` task 4.5. It is the source text for `ical4j.publishing-conventions`. **DONE: recorded in `archive/2026-09-25-standardise-build-publishing/design.md`, "Resulting uniform configuration". Its licence-URL line is stale: `ical4j` has since moved to `ical4j/master/LICENSE.txt` (see design.md Open Questions).**

## 1. Phase 1 — Create `ical4j-build-logic`

- [ ] 1.1 Create the repository with a minimal hand-written publishing setup (bootstrap; it cannot consume its own conventions)
- [ ] 1.2 `ical4j.java-library-conventions`: Java release target (parameterised, independent of the build JDK), `java-library` + `groovy`, javadoc options, JaCoCo, JUnit Platform + Spock wiring, bnd manifest attributes
- [ ] 1.3 `ical4j.publishing-conventions`: vanniktech, POM DSL with constant `url = 'http://ical4j.github.io'` and `scm` derived from `rootProject.name` (overridable for `ical4j-command`), signing toggles, `group` parameterised
- [ ] 1.4 `ical4j.release-conventions`: axion `scmVersion` with `prefix = "${rootProject.name}-"`
- [ ] 1.5 `ical4j.revapi-conventions`: revapi plugin (`com.palantir.revapi`, converging 1.7.0 → core's 2.5.0) and baseline wiring
- [ ] 1.6 Shared version catalog: Groovy, Spock, JUnit, Log4j at single converged versions (Hamcrest and Testcontainers are each used by one repo and stay local)
- [ ] 1.7 Publish `build-logic` and the catalog as a snapshot; confirm both resolve from an external build
- [ ] 1.8 Confirm plugins compose additively: a consumer can apply conventions and still add its own tasks and source sets

## 2. Phase 2 — Pilot on `ical4j-zoneinfo-outlook`

- [ ] 2.1 Converge Gradle wrapper to the agreed version; `./gradlew build` green
- [ ] 2.2 Converge bnd/axion versions; **diff the generated jar manifest before and after**, because bnd version changes alter manifest content
- [ ] 2.3 Consume the shared catalog from `settings.gradle`; delete the local `gradle/libs.versions.toml`
- [ ] 2.4 Apply `java-library-conventions`, `publishing-conventions`, `release-conventions`
- [ ] 2.5 Delete the superseded local configuration
- [ ] 2.6 Diff the generated POM against pre-adoption; reconcile every difference
- [ ] 2.7 Confirm `./gradlew build` green and a snapshot publishes from CI
- [ ] 2.8 Confirm the build file is ~10 lines. If it is not, the plugins are wrong: fix them before proceeding
- [ ] 2.9 Write up the adoption procedure. It is the template for every repo below

## 3. Phase 3 — Roll out to satellites

One PR per repo, each following the Phase 2 procedure. Each repo is independently revertible.

- [ ] 3.1 `ical4j-extensions` (uses revapi; licence URL is its own `LICENSE.txt`)
- [ ] 3.2 `ical4j-serializer` (group `org.ical4j`; targets 11 on a JDK 17 toolchain plus the foojay resolver; extra deps Jackson, j2html stay local)
- [ ] 3.3 `ical4j-template` (group `org.ical4j`; Java 17; jte stays local; **largest convergence risk**: bnd is commented out today, so adoption adds an OSGi manifest for the first time; Gradle 9.2.1; JUnit 5.10.2, Groovy 3.0.22 and Spock 2.4-M4 all behind)
- [ ] 3.4 `ical4j-integration` (multi-module; apply at the point agreed in 0.2; axion 1.15.1, Groovy 3.0.22, Spock 2.4-M4, Log4j 2.23.1 all behind; no BouncyCastle force; drop its repo-level CI secrets that shadow the org-level ones)
- [ ] 3.5 `ical4j-command` (multi-module; Java 17; root project `ict`, so the SCM URL needs the override and tags stay `ict-*`; no bnd today, so adoption adds an OSGi manifest; keep the GraalVM native-image tasks local)
- [ ] 3.6 `ical4j-vcard` (uses revapi; reconcile the 1.x-maintenance branch config per 0.2; no live feature branch: `fix-gender-fn-validation` reached `develop` on 2026-08-20)
- [ ] 3.7 `ical4j-connector` (multi-module × 4; uses revapi with `revApiExcludedProjects`; Testcontainers stays local; no live feature branch: `feat/complete-msgraph-connector` no longer exists)

## 4. Phase 4 — Reusable workflows

- [ ] 4.1 Extract `workflow_call` entry points for build, release and snapshot publishing from core's `run-build.yml`, `publish-release.yml` and `publish-snapshots.yml`, alongside the existing `test.yml`, and switch core's own triggers to call them
- [ ] 4.2 SHA-pin every third-party action, matching core's existing `gradle/actions/setup-gradle@0723195…` (v5.0.2) practice; replace the v4.0.0 `af1da67…` pins (`ical4j-zoneinfo-outlook`, `ical4j-connector`) and `ical4j-command`'s unpinned `@v4`
- [ ] 4.3 Retire the deprecated `gradle/gradle-build-action@v2` wherever it remains (`ical4j-connector`, `-extensions`, `-integration`, `-serializer`, `-template`, `-zoneinfo-outlook`)
- [ ] 4.4 Agree and apply a deliberate CI JDK matrix (currently 17 for builds, 17 + 21 in `test.yml` and core's release check, GraalVM 25 for `ical4j-command`'s native job, none of it with a stated rationale)
- [ ] 4.5 Point all eight satellites at the shared workflows, retiring `create-release.yml` and `ical4j-command`'s `release.yml` in favour of the tag-triggered release model (six already call `test.yml`; `ical4j-command` and `ical4j-integration` call nothing shared)
- [ ] 4.6 Confirm every repo's CI is green and still publishes snapshots

## 5. Phase 5 — `ical4j` core

- [ ] 5.1 Apply the conventions to core, keeping locally: its feature variants, Error Prone/NullAway, `timezoneIndependenceTest`, the Groovy 6 check, and the BouncyCastle force. If #1039 has merged, apply them to the `ical4j-groovy` subproject too
- [ ] 5.2 Diff the generated POM(s) and jar manifest(s) against pre-adoption; feature-variant capability metadata MUST be unchanged
- [ ] 5.3 Confirm `./gradlew check` green, including `timezoneIndependenceTest` and the JaCoCo 0.7 threshold
- [ ] 5.4 If core fits badly, revert and record why. The change stands without it

## 6. Phase 6 — Verification

- [ ] 6.1 Every migrated repo's `build.gradle` is ≤ ~20 lines of non-dependency configuration
- [ ] 6.2 Exactly one Gradle wrapper version, one bnd, one axion, one revapi across all repos
- [ ] 6.3 No repo retains a local `gradle/libs.versions.toml` except for genuinely repo-specific libraries
- [ ] 6.4 Every repo publishes a snapshot from CI after migration
- [ ] 6.5 Prove the mechanism end-to-end: make one shared-config change in `build-logic`, publish, and confirm it reaches every repo
- [ ] 6.6 Validate this change: `openspec validate extract-build-conventions --strict`
