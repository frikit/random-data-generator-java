#!/bin/bash
# Verify that a proposed release version matches the checked-in release facts.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="${1:-}"
MODE="${2:-prepare}"
FACTS_FILE="${REPO_ROOT}/gradle.properties"
CHANGELOG="${REPO_ROOT}/CHANGELOG.md"

fail() {
    echo "Release facts check failed: $*" >&2
    exit 1
}

fact() {
    local key="$1"
    awk -F= -v key="${key}" '$1 == key { print substr($0, index($0, "=") + 1) }' "${FACTS_FILE}"
}

if [[ ! "${VERSION}" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?$ ]]; then
    fail "expected a SemVer release version, got ${VERSION:-<missing>}"
fi

if [[ "${MODE}" != "prepare" && "${MODE}" != "resume" ]]; then
    fail "mode must be prepare or resume, got ${MODE}"
fi

# The modules must depend on a core release from Maven Central, never on the development version that
# scripts/install_core.sh builds, and the verification metadata must then trust no core build.
CORE_VERSION="$(fact coreVersion)"
[[ "${CORE_VERSION}" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]] ||
    fail "coreVersion is ${CORE_VERSION}; a release needs a random-data-generator-core release from Maven Central"
if grep -Eq '<trust [^>]*name="random-data-generator-core"' "${REPO_ROOT}/gradle/verification-metadata.xml"; then
    fail "gradle/verification-metadata.xml still trusts unverified random-data-generator-core builds; record the checksums of core ${CORE_VERSION} and remove the <trust> entry"
fi

LATEST_GA_VERSION="$(fact latestGaVersion)"
DEVELOPMENT_VERSION="$(fact developmentVersion)"

[[ "${LATEST_GA_VERSION}" == "${VERSION}" ]] ||
    fail "latestGaVersion is ${LATEST_GA_VERSION}, expected ${VERSION}"

if [[ "${MODE}" == "prepare" ]]; then
    [[ "${DEVELOPMENT_VERSION}" == "${VERSION}-SNAPSHOT" ]] ||
        fail "developmentVersion is ${DEVELOPMENT_VERSION}, expected ${VERSION}-SNAPSHOT"
fi

grep -Eq "^## \[${VERSION//./\\.}\] - [0-9]{4}-[0-9]{2}-[0-9]{2}$" "${CHANGELOG}" ||
    fail "CHANGELOG.md has no dated ${VERSION} release heading"
grep -Fq "[Unreleased]: https://github.com/frikit/random-data-generator-java/compare/v${VERSION}...HEAD" "${CHANGELOG}" ||
    fail "CHANGELOG.md Unreleased link does not start at v${VERSION}"

# The previous release is the next dated release heading below this one.
PREVIOUS_VERSION="$(awk -v heading="## [${VERSION}] - " '
    index($0, heading) == 1 { found = 1; next }
    found && /^## \[[^]]+\] - [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]$/ {
        sub(/^## \[/, "")
        sub(/\].*$/, "")
        print
        exit
    }
' "${CHANGELOG}")"
if [[ -z "${PREVIOUS_VERSION}" ]]; then
    # The first release has no earlier heading: its link names its own tag instead of a comparison.
    grep -Fq "[${VERSION}]: https://github.com/frikit/random-data-generator-java/releases/tag/v${VERSION}" "${CHANGELOG}" ||
        fail "CHANGELOG.md has no dated release heading below ${VERSION}, and its ${VERSION} link does not name tag v${VERSION}"
    echo "Release facts verified: ${VERSION}, the first release (${MODE} mode)."
    exit 0
fi
grep -Fq "[${VERSION}]: https://github.com/frikit/random-data-generator-java/compare/v${PREVIOUS_VERSION}...v${VERSION}" "${CHANGELOG}" ||
    fail "CHANGELOG.md ${VERSION} link does not start at the previous release v${PREVIOUS_VERSION}"

echo "Release facts verified: ${VERSION} after ${PREVIOUS_VERSION} (${MODE} mode)."
