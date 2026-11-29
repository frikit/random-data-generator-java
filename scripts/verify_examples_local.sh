#!/bin/bash
# Publish local artifacts and run the consumer examples against them.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLEW="${REPO_ROOT}/gradlew"
DEFAULT_VERSION="$(awk -F= '$1 == "developmentVersion" { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/gradle.properties")"
PUBLISHED_MODULES="$(awk -F= '$1 == "publishedModules" { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/gradle.properties")"
CORE_VERSION="$(awk -F= '$1 == "coreVersion" { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/gradle.properties")"
VERSION="${RDG_VERSION:-${DEFAULT_VERSION}}"

if [[ -z "${PUBLISHED_MODULES}" || -z "${CORE_VERSION}" ]]; then
    echo "gradle.properties must define publishedModules and coreVersion." >&2
    exit 1
fi
PUBLISH_TASKS=()
IFS=',' read -r -a published_modules <<< "${PUBLISHED_MODULES}"
for module in "${published_modules[@]}"; do
    PUBLISH_TASKS+=(":${module}:publishToMavenLocal")
done

step() { echo; echo "==> $*"; }

cd "${REPO_ROOT}"

"${REPO_ROOT}/scripts/require_java21.sh"
"${REPO_ROOT}/scripts/install_core.sh"

step "Publish random-data-generator modules ${VERSION} to Maven local"
"${GRADLEW}" \
    "${PUBLISH_TASKS[@]}" \
    -PreleaseVersion="${VERSION}" \
    --no-daemon \
    --console=plain

step "Verify Java + Gradle integration modules example"
"${GRADLEW}" -p "${REPO_ROOT}/examples/java-gradle-integrations" -PrdgVersion="${VERSION}" \
    -PrdgCoreVersion="${CORE_VERSION}" test --no-daemon --console=plain

step "Verify Java + Maven integration modules example"
(
    cd "${REPO_ROOT}/examples/java-maven-integrations"
    mvn -q -Drdg.version="${VERSION}" -Drdg.core.version="${CORE_VERSION}" test
)

step "Verify Java 21 named-module consumers of the integration modules"
"${GRADLEW}" -p "${REPO_ROOT}/examples/java-jpms" -PrdgVersion="${VERSION}" verifyJpms --no-daemon --console=plain
