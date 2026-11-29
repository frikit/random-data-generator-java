#!/bin/bash
# Verify published artifacts from Maven Central without Maven-local resolution.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="${RDG_VERSION:-}"
MAVEN_REPOSITORY="$(mktemp -d "${TMPDIR:-/tmp}/random-data-generator-central-m2.XXXXXX")"

cleanup() {
    rm -rf "${MAVEN_REPOSITORY}"
}
trap cleanup EXIT

if [[ -z "${VERSION}" ]]; then
    echo "RDG_VERSION must name the published version to verify (for example 2.3.0)." >&2
    exit 1
fi
if [[ "${VERSION}" == *SNAPSHOT* ]]; then
    echo "RDG_VERSION must be a published non-SNAPSHOT version, got: ${VERSION}" >&2
    exit 1
fi

"${REPO_ROOT}/scripts/require_java21.sh"

step() { echo; echo "==> $*"; }

CORE_VERSION="${RDG_CORE_VERSION:-$(awk -F= '$1 == "coreVersion" { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/gradle.properties")}"
if [[ "${CORE_VERSION}" == *-dev.* ]]; then
    echo "coreVersion ${CORE_VERSION} is not on Maven Central; set RDG_CORE_VERSION to the core release to verify with." >&2
    exit 1
fi

step "Verify Java Maven integration consumer from Maven Central"
(
    cd "${REPO_ROOT}/examples/java-maven-integrations"
    mvn -q -Dmaven.repo.local="${MAVEN_REPOSITORY}" -Drdg.version="${VERSION}" -Drdg.core.version="${CORE_VERSION}" test
)

step "Verify Java Gradle integration consumer from Maven Central"
"${REPO_ROOT}/gradlew" -p "${REPO_ROOT}/examples/java-gradle-integrations" -PrdgVersion="${VERSION}" \
    -PrdgCoreVersion="${CORE_VERSION}" -PrdgRepository=central test --no-daemon --console=plain

echo "Maven Central consumer verification passed for random-data-generator ${VERSION}."
