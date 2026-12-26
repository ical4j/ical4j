## Context

Survey of the nine ecosystem repos, 2026-07-21. Refreshed 2026-12-24 against each repo's committed `develop` branch.

**What is duplicated.** `ical4j-vcard/build.gradle` (171 lines) vs `ical4j-extensions/build.gradle` (157 lines) differ only in: plugin versions (drift, not intent), description, dependencies, javadoc `links`, axion tag prefix and branch entries, SCM URLs, licence URL, and revapi baseline. Structurally they are the same file. The same holds for `ical4j-serializer`, `ical4j-template` and `ical4j-zoneinfo-outlook`. Since `standardise-build-publishing` the `mavenPublishing` block is the same in all nine repos too, apart from the values listed in that change's "Resulting uniform configuration".

**What has drifted.** Three Gradle wrapper versions (8.5 in six repos, 9.1.0, 9.2.1 in two). Two bnd versions (7.2.3 in core, 7.1.0 in six), plus `ical4j-template` and `ical4j-command`, which apply no bnd at all. axion-release spans 1.15.1–1.21.1, and revapi is 1.7.0 in the three satellites that use it vs 2.5.0 in core. Catalog skew is mild: all nine compile with Groovy 3.0.x (3.0.22 or 3.0.25), with Spock 2.4-M4 or 2.4-M7, JUnit 5.10.2 or 5.14.1, and Log4j 2.23.1–2.26.1. `ical4j-integration` and `ical4j-template` are the laggards on every axis. Core also runs a Groovy 6.0.0 compatibility check (`groovy6ExtensionTest`), but that is a separate test runtime and does not change the Groovy 3 compile line. There is no Groovy 3-vs-4 schism to resolve, so convergence is a patch-level exercise.

**What already works.** Reusable workflows. Six satellites (`ical4j-vcard`, `ical4j-extensions`, `ical4j-serializer`, `ical4j-template`, `ical4j-zoneinfo-outlook`, `ical4j-connector`) call `ical4j/ical4j/.github/workflows/test.yml@develop` from `publish-snapshots.yml`. `ical4j-command` and `ical4j-integration` do not. The mechanism is proven, but the rollout stopped partway. `test.yml` is still the only `workflow_call` entry point in `ical4j`, and the action pins have drifted: core and vcard are on `gradle/actions/setup-gradle@0723195…` (v5.0.2), `ical4j-zoneinfo-outlook/build.yml` and `ical4j-connector/check.yml` are on `@af1da67…` (v4.0.0), `ical4j-command` uses the unpinned `@v4`, and six repos still call the deprecated `gradle/gradle-build-action@v2`.

**Precondition — met.** `standardise-build-publishing` completed on 2026-09-25 (archived as `2026-09-25-standardise-build-publishing`). All nine repos publish via `com.vanniktech.maven.publish` 0.34.0 to the Central Portal, and the resulting configuration is recorded in that change's design.md.

## Goals / Non-Goals

**Goals**
- One definition of shared build configuration, consumed by all nine repos.
- Drift becomes structurally impossible for anything the plugins own.
- A change to shared config is one edit plus a rollout, not nine independent edits.
- Adoption is incremental and individually revertible.

**Non-Goals**
- Merging repositories.
- Changing coordinates, versions, or release lines of published libraries.
- Extracting configuration that cannot be extracted (the BouncyCastle force).

## Decisions

### D1. Convention plugins in a standalone `ical4j-build-logic` repo

Four plugins, split by concern so a repo takes only what applies:

| Plugin | Owns |
|---|---|
| `ical4j.java-library-conventions` | Java release target, `java-library` + `groovy`, javadoc options, JaCoCo, JUnit Platform + Spock wiring, bnd manifest attributes |
| `ical4j.publishing-conventions` | vanniktech plugin, POM (`name`/`description`/`url`/`licences`/`developers`/`scm`), signing toggles |
| `ical4j.release-conventions` | axion `scmVersion`, tag prefix, branch version creators |
| `ical4j.revapi-conventions` | revapi plugin and baseline wiring. Applied only by the four repos that use it: `ical4j`, `ical4j-vcard`, `ical4j-extensions`, `ical4j-connector` |

**Why a standalone repo rather than hosting build-logic inside `ical4j`:** hosting it here creates a dependency cycle, because `ical4j`'s build would consume a plugin published by `ical4j`. Bootstrapping that is possible but unpleasant, and it makes `ical4j` unbuildable from a clean checkout until the plugin is published. A separate repo has no cycle.

**Rejected — `buildSrc` per repo:** `buildSrc` is build-local. Nine `buildSrc` directories is the same duplication one level down.

**Rejected — a single "kitchen sink" plugin:** `ical4j-serializer`, `ical4j-template`, `ical4j-command`, `ical4j-integration` and `ical4j-zoneinfo-outlook` do not use revapi. Forcing it on them means either applying an unused plugin or adding disable flags. Splitting by concern is cheaper.

### D2. Derive variation from `rootProject.name`; parameterise only what genuinely varies

The tag prefix is a mechanical function of the root project name in every repo:

```groovy
// ical4j.release-conventions
scmVersion {
    tag { prefix = "${rootProject.name}-" }    // ical4j-, ical4j-vcard-, ict-, …
    versionCreator 'versionWithBranch'
}

// ical4j.publishing-conventions
mavenPublishing {
    pom {
        url = 'http://ical4j.github.io'       // identical across all nine
        scm { url = "https://github.com/ical4j/${rootProject.name}" }  // overridable, see below
        licenses { … }   // each repo's own licence file (D8)
        developers { … } // identical across all nine
    }
}
```

`rootProject.name`, not `project.name`: in the multi-module repos (`ical4j-connector`, `ical4j-command`, `ical4j-integration`) the plugins are applied per subproject, where `project.name` is e.g. `ical4j-connector-api`. The tag prefix and SCM URL belong to the repository, not to the module.

The POM `url` is not derived. It is `http://ical4j.github.io` in all nine repos, so it is a constant.

Genuinely varying, and therefore parameterised via an extension or `gradle.properties`:
- **`group`**: `org.mnode.ical4j` for `ical4j`, `ical4j-vcard`, `ical4j-extensions` and `ical4j-zoneinfo-outlook`. `org.ical4j` for `ical4j-serializer`, `ical4j-template`, `ical4j-connector`, `ical4j-command` and `ical4j-integration`. The plugin MUST NOT hardcode a group.
- **Java release target**: 11 for most, 17 for `ical4j-template` and `ical4j-command`. This is the bytecode target (`sourceCompatibility` today), not the build JDK. Every repo already builds on JDK 17: core needs it for Error Prone/NullAway, and `ical4j-serializer` sets a JDK 17 toolchain while targeting 11.
- **Licence filename and release branch**: `LICENSE` or `LICENSE.txt`, and `master` or `main` (D8).
- **SCM URL override**: `ical4j-command`'s root project is `ict` but its repository is `ical4j-command`, so derivation needs an override for this one repo.
- **`description`**, **dependencies**, **revapi baseline**: stay in the consuming build.

Two known exceptions to the derivation, both to be reconciled during adoption rather than encoded as special cases:
- **Branch entries.** `ical4j` keeps `branchPrefix` entries for its 1.x and 2.x maintenance branches, `ical4j-vcard` has `branchPrefix`/`branchVersionCreator` entries for its 1.x maintenance branch, and `ical4j-command` uses `branchVersionCreator = ['main': 'simple']`.
- **Licence URLs.** Repos still disagree. `standardise-build-publishing` D4 deliberately preserved the inconsistency so its POM diffs stayed clean, so this change had to settle them. D8 does: each repo cites its own file.

### D3. Version catalog published as a TOML artifact

One catalog, published from `ical4j-build-logic`, consumed in each `settings.gradle`:

```groovy
dependencyResolutionManagement {
    versionCatalogs {
        create('libs') { from('org.mnode.ical4j:ical4j-catalog:<version>') }
    }
}
```

The shared catalog covers the stack every repo uses: Groovy, Spock, JUnit and Log4j. That is where all the observed skew is. Repos needing a library used by only one repo declare it locally, as D4 and the spec require. That includes Hamcrest (only `ical4j` uses it), Testcontainers (only `ical4j-connector` uses it, now that core has dropped it), jte for `ical4j-template`, Jackson for `ical4j-serializer`, and jparsec/caffeine/Groovy 6 for `ical4j`.

Catalog and plugins are versioned and released together from one repo, so a consumer upgrading one gets the other consistently.

### D4. `ical4j` core is a consumer, not a special case, but keeps its extras locally

Core has configuration nothing else has:
- four feature variants (`caffeineTimezoneCache`, `filterExpressions`, `groovyDsl`, `schemaValidation`)
- Error Prone with NullAway, and the Guava pin on its annotation-processor path
- the `timezoneIndependenceTest` task
- the `groovy6ExtensionTest` task and its `groovy6TestRuntime` configuration
- the BouncyCastle force (shared with seven satellites, but not extractable)

None of that generalises. (The Podman socket handling for Testcontainers that an earlier revision listed here is gone. Core removed Testcontainers.)

Core therefore applies the conventions for the shared 80% and keeps its specifics in its own `build.gradle`. Convention plugins compose additively, so this needs no plugin support.

**Pending change to core's shape:** PR #1039 (`groovy-module-split`, open as of 2026-12-24) moves the Groovy DSL into an `ical4j-groovy` subproject published as `org.mnode.ical4j:ical4j-groovy`. It removes the `groovyDsl` feature variant and the Groovy 6 check from the root build. If it merges first, core becomes a multi-module consumer like `ical4j-connector`. The feature-variant requirement then covers three variants, and `ical4j-groovy` gets its own POM to diff.

**Core is migrated last.** It is the most-consumed artifact and the most complex build, and the pilot must not be the thing that breaks if adoption goes wrong. If core turns out to fit badly, it stays unmigrated, and the change still delivers most of its value from the eight satellites.

### D5. Pilot on `ical4j-zoneinfo-outlook`; it absorbs every subsequent build-logic release first

`ical4j-zoneinfo-outlook` has the smallest build (107 lines), one dependency (`libs.ical4j`), no revapi, no feature variants, and no live feature branch. If the convention plugins cannot express it cleanly, they are wrong.

Beyond the pilot, it stays the canary: each new `build-logic` version is adopted there and verified before the other repos bump. This is the main mitigation for the coupling risk in D6.

### D6. Separate repos now; the design does not prejudge a monorepo

Distribution differs between the two worlds, but the consuming code does not:

```
   SEPARATE REPOS (this change)        MONOREPO (possible later)
   build-logic published to Central    build-logic/ as includeBuild
   each repo pins a version            no version at all
   config change = publish + 9 PRs     config change = 1 commit
   ────────────────────────────────────────────────────────────
   plugins { id 'ical4j.java-library-conventions' }   ← identical
```

Because consumers only ever reference plugin IDs, a later merge relocates `build-logic` and deletes version pins without touching a single `plugins {}` block. Doing this change first therefore does not commit to either answer. It also removes boilerplate from the list of reasons to merge, so that decision can be made on its actual merits (atomic cross-library change, single CI verdict).

### D7. Finish the reusable-workflow rollout; keep hosting them in `ical4j`

`ical4j` is the precedent: six satellites already consume its `test.yml`. Moving the workflows to `ical4j-build-logic` would mean re-pointing six working consumers for no gain, so the workflows stay here.

`ical4j`'s own workflows no longer match the names the satellites use. Since `improve-release-process` (archived 2026-12-20), core has `run-build.yml`, `run-check.yml`, `publish-snapshots.yml` and a tag-triggered `publish-release.yml`, and no `build.yml` or `create-release.yml`. Only `test.yml` is a `workflow_call` entry point. The rollout therefore starts by extracting `workflow_call` entry points for build, release and snapshot publishing out of core's current workflows, and core's own triggers then call them. `publish-release.yml` is the target release model. `ical4j-vcard` and `ical4j-integration` have already copied it, and `create-release.yml` and `ical4j-command`'s `release.yml` are retired in its favour.

The rest of the rollout:
- every repo consumes the shared build, release and snapshot-publish workflows
- all third-party actions SHA-pinned as core already does
- the deprecated `gradle/gradle-build-action@v2` retired
- the CI JDK matrix stated deliberately rather than inherited by accident

Today the matrix is JDK 17 for builds everywhere and 17 + 21 in `test.yml` and core's release check, plus GraalVM 25 for `ical4j-command`'s native-image job.

### D8. Each repo's POM cites its own licence file

The licence URL in each POM points at the licence file in that repo, on its release branch:

| Repo | Licence URL path |
|---|---|
| `ical4j` | `ical4j/master/LICENSE.txt` |
| `ical4j-vcard`, `ical4j-extensions` | `<repo>/master/LICENSE.txt` |
| `ical4j-template`, `ical4j-connector`, `ical4j-zoneinfo-outlook`, `ical4j-integration` | `<repo>/master/LICENSE` |
| `ical4j-serializer`, `ical4j-command` | `<repo>/main/LICENSE` |

All nine licences are BSD-3-Clause, but the copyright lines differ. `ical4j-serializer`, `ical4j-template` and `ical4j-command` say "iCal4j" (2021, 2019, 2022), while the rest say "2012, Ben Fortuna". A single shared URL would make three POMs cite a copyright line their own repo doesn't use.

The URLs were corrected ahead of this change, on 2026-12-24, in one PR per repo. Before that, six satellites linked to `ical4j/ical4j/master/LICENSE`, and `ical4j-zoneinfo-outlook` linked to its own `LICENSE.txt`. Both paths returned 404. `ical4j-integration` had no licence file, so its PR adds one, using core's text, whose copyright line matches its source headers. Its URL resolves once that file reaches `master`.

The convention plugin therefore cannot hardcode the licence URL. The repo part derives from the repository name, but the filename (`LICENSE` or `LICENSE.txt`) and the release branch (`master` or `main`) vary. Both become parameters with defaults: `LICENSE` and `master`, the most common values. Renaming the files to remove the parameter is rejected, because raw GitHub URLs don't follow renames, and every published POM that cites the current names would break.

**Rejected: one shared URL (`ical4j/ical4j/master/LICENSE.txt`).** Simplest for the plugin, but it misstates the copyright line for three repos.

**Rejected: renaming core's file to `LICENSE`.** It would repair links in satellite releases already published with `ical4j/master/LICENSE`, but break the link in every published core release (3.x and 4.x), because POMs on Central can't be changed.

## Risks / Trade-offs

| Risk | Mitigation |
|---|---|
| **Shared failure domain**: one bad release breaks nine builds | Pinned versions only, never dynamic; pilot repo absorbs each release first (D5); a bad version is skipped, not hotfixed |
| Rollout tax: publish + 9 PRs per change | Renovate/Dependabot automates the bumps; accepted cost of not merging repos, and stated plainly so a monorepo decision can weigh it |
| Convergence breaks a build or changes output (bnd introduced to `ical4j-template`/`ical4j-command`, Gradle 8→9) | Convergence is a separate step per repo, reviewed independently of convention adoption; manifests diffed |
| Over-abstraction: plugins accrete flags for one-off cases | Anything needed by only one repo stays in that repo (D4). A parameter is added only when two repos need it differently |
| `ical4j` core does not fit | Migrated last; may stay unmigrated without invalidating the change |
| Core's shape changes mid-change (#1039 Groovy module split) | Core is last; its adoption task follows whichever shape `develop` has by then |
| Build-logic itself needs the publishing config it defines | Bootstrap with minimal hand-written publishing; it is one small repo, not nine |

## Open Questions

- Do the maintenance-branch `branchPrefix`/`branchVersionCreator` entries (`ical4j` 1.x/2.x, `ical4j-vcard` 1.x, `ical4j-command` `main`) belong in the shared `release-conventions`, or stay local to those repos?
- Target Gradle wrapper version: 9.2.1 (highest in use, two repos) or 8.5 (six repos)? This determines how much convergence risk lands on the six repos on 8.5.
- Should `ical4j-connector`, `ical4j-integration` and `ical4j-command`, which are already multi-module, apply conventions in their `configure(subprojects)` blocks, or per module? This affects how the plugins handle root projects that publish nothing. If #1039 merges, `ical4j` joins this group.
