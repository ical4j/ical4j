SHELL:=/bin/bash
# Optional local settings (GRADLE_VERSION); make works without it.
-include .env

NEXT_VERSION=$(wordlist 2,$(words $(MAKECMDGOALS)),$(MAKECMDGOALS))
CHANGE_JUSTIFICATION=$(wordlist 2,$(words $(MAKECMDGOALS)),$(MAKECMDGOALS))

.PHONY: all gradlew clean check test build zoneinfo currentVersion markNextVersion listApiChanges approveApiChanges \
	verify release publishRelease

all: check

gradlew:
	./gradlew wrapper --gradle-version=$(GRADLE_VERSION) --distribution-type=bin

clean:
	./gradlew clean

check:
	./gradlew check

test:
	./gradlew test

build:
	./gradlew build

zoneinfo:
	docker pull benfortuna/tzurl && \
        docker run -v $(pwd)/src/main/resources/zoneinfo:/zoneinfo -it benfortuna/tzurl rsync -av --delete /usr/local/apache2/htdocs/zoneinfo / && \
        docker run -v $(pwd)/src/main/resources/zoneinfo-global:/zoneinfo-global -it benfortuna/tzurl rsync -av --delete /usr/local/apache2/htdocs/zoneinfo-global /

currentVersion:
	./gradlew -q currentVersion

markNextVersion:
	./gradlew markNextVersion -Prelease.version=$(NEXT_VERSION)

listApiChanges:
	./gradlew revapi

approveApiChanges:
	./gradlew :revapiAcceptAllBreaks --justification $(CHANGE_JUSTIFICATION)

install:
	./gradlew publishToMavenLocal

verify:
	./gradlew verify

# Tags the release and pushes the tag; the Publish release workflow then publishes it (see RELEASING.md).
release: verify
	./gradlew release

# Re-runs the Publish release workflow for an existing tag, e.g. make publishRelease TAG=ical4j-4.5.1
publishRelease:
	@test -n "$(TAG)" || { echo "Usage: make publishRelease TAG=ical4j-X.Y.Z"; exit 1; }
	gh workflow run publish-release.yml -f tag=$(TAG)

# Targets such as markNextVersion and approveApiChanges take extra words as arguments (see NEXT_VERSION and
# CHANGE_JUSTIFICATION above). Treat those words as no-op targets so make does not fail with "No rule to make target".
%:
	@:
