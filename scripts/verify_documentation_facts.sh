#!/bin/bash
# Verify public documentation against the release, module and core facts in gradle.properties.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FACTS_FILE="${REPO_ROOT}/gradle.properties"

fact() {
    local key="$1"
    awk -F= -v key="${key}" '$1 == key { print substr($0, index($0, "=") + 1) }' "${FACTS_FILE}"
}

fail() {
    echo "Documentation facts check failed: $*" >&2
    exit 1
}

# Fail with <message> when the extended regular expression matches any line of the given files or
# directories. Uses portable grep (BSD and GNU) and treats grep errors (exit >= 2: missing path,
# unreadable file, missing tool) as failures, so a renamed file cannot read as "no match".
# Usage: reject_pattern <message> <ERE> [grep options...] <path>...
# BSD grep stops parsing options at the first path, so options must precede the paths.
reject_pattern() {
    local message="$1" pattern="$2" status=0
    shift 2
    grep -rEnI -e "${pattern}" "$@" || status=$?
    case "${status}" in
        0) fail "${message}" ;;
        1) ;;
        *) fail "could not search for /${pattern}/ (grep exit status ${status})" ;;
    esac
}

DEVELOPMENT_VERSION="$(fact developmentVersion)"
LATEST_GA_VERSION="$(fact latestGaVersion)"
JAVA_MINIMUM_VERSION="$(fact javaMinimumVersion)"
PUBLISHED_MODULES="$(fact publishedModules)"
CORE_VERSION="$(fact coreVersion)"
CORE_REVISION="$(fact coreRevision)"

for value in "${DEVELOPMENT_VERSION}" "${JAVA_MINIMUM_VERSION}" "${PUBLISHED_MODULES}" "${CORE_VERSION}"; do
    [[ -n "${value}" ]] || fail "a required gradle.properties fact is empty"
done

# While core is a development build, its version names the commit that scripts/install_core.sh builds.
if [[ "${CORE_VERSION}" == *-dev.* ]]; then
    [[ "${CORE_REVISION}" =~ ^[0-9a-f]{40}$ ]] || fail "coreRevision must be a full 40-character commit SHA"
    [[ "${CORE_VERSION}" == "1.0.0-dev.${CORE_REVISION:0:12}" ]] \
        || fail "coreVersion ${CORE_VERSION} is not 1.0.0-dev.<the first 12 characters of coreRevision>"
fi

# The version that installation docs show: the latest release, or before the first release the version that
# the development line will release.
DOCUMENTED_VERSION="${LATEST_GA_VERSION:-${DEVELOPMENT_VERSION%-SNAPSHOT}}"

# Before the first release checkApiCompatibility has no baseline and checks nothing. Once the line has moved past a
# release (the close-out commit after it), the public API of that release must be protected.
API_BASELINE_VERSION="$(fact apiBaselineVersion)"
if [[ -n "${LATEST_GA_VERSION}" && "${DEVELOPMENT_VERSION}" != "${LATEST_GA_VERSION}-SNAPSHOT" \
    && -z "${API_BASELINE_VERSION}" ]]; then
    fail "apiBaselineVersion is empty although ${LATEST_GA_VERSION} is released; set it to the release whose API ${DEVELOPMENT_VERSION} keeps"
fi

IFS=',' read -r -a modules <<< "${PUBLISHED_MODULES}"
for module in "${modules[@]}"; do
    grep -Fq "io.github.frikit:random-data-generator-${module}:${DOCUMENTED_VERSION}" "${REPO_ROOT}/README.md" \
        || fail "README has no random-data-generator-${module}:${DOCUMENTED_VERSION} coordinate"
    grep -Fq "\`${module}/\`" "${REPO_ROOT}/AGENTS.md" || fail "AGENTS.md repository layout does not list ${module}/"
done

if [[ -n "${LATEST_GA_VERSION}" ]]; then
    grep -Fq "The latest released version is \`${LATEST_GA_VERSION}\`" "${REPO_ROOT}/README.md" || fail "README latest GA version is stale"
    grep -Fq "The latest stable release is \`${LATEST_GA_VERSION}\`" "${REPO_ROOT}/VERSIONING.md" || fail "version policy latest GA is stale"
else
    grep -Fq "No version is released yet; the first release will be \`${DOCUMENTED_VERSION}\`" "${REPO_ROOT}/README.md" || fail "README does not say that ${DOCUMENTED_VERSION} is the first release"
    grep -Fq "No stable release exists yet; the first will be \`${DOCUMENTED_VERSION}\`" "${REPO_ROOT}/VERSIONING.md" || fail "version policy does not say that ${DOCUMENTED_VERSION} is the first release"
fi
grep -Fq "current repository development line: \`${DEVELOPMENT_VERSION}\`" "${REPO_ROOT}/README.md" || fail "README development version is stale"
grep -Fq "The repository development line is \`${DEVELOPMENT_VERSION}\`" "${REPO_ROOT}/VERSIONING.md" || fail "version policy development line is stale"
# javaMinimumVersion is also the --release of the Java modules (build.gradle.kts).
grep -Fq "toolkit for Java ${JAVA_MINIMUM_VERSION} and later" "${REPO_ROOT}/README.md" || fail "README Java minimum is stale"
grep -Fq "| All modules | Java ${JAVA_MINIMUM_VERSION} or later" "${REPO_ROOT}/VERSIONING.md" || fail "version policy Java minimum is stale"

PROPERTIES_FILE="${REPO_ROOT}/spring-boot-starter/src/main/java/io/github/frikit/rdg/spring/RdgProperties.java"
reject_pattern "Spring properties still claim SecureRandom is the unseeded default" 'SecureRandom' "${PROPERTIES_FILE}"

# Every property that the starter documents in its configuration metadata is a field of RdgProperties.
METADATA_NAMES="$(python3 -I - "${REPO_ROOT}/spring-boot-starter/src/main/resources/META-INF/additional-spring-configuration-metadata.json" <<'PYTHON'
import json, sys
with open(sys.argv[1], encoding="utf-8") as metadata:
    print("\n".join(sorted(p["name"] for p in json.load(metadata)["properties"])))
PYTHON
)"
while IFS= read -r name; do
    [[ "${name}" == rdg.* ]] || fail "configuration metadata names ${name}, outside the rdg prefix"
    field="$(awk -F- '{ out = $1; for (i = 2; i <= NF; i++) out = out toupper(substr($i, 1, 1)) substr($i, 2); print out }' <<< "${name#rdg.}")"
    grep -Eq "private [A-Za-z0-9_.<>]+ ${field};" "${PROPERTIES_FILE}" \
        || fail "configuration metadata names ${name}, which RdgProperties does not bind as ${field}"
done <<< "${METADATA_NAMES}"

reject_pattern "current installation documentation contains snapshot coordinates" \
    'io\.github\.frikit:random-data-generator-[^`" ]*:[0-9]+\.[0-9]+\.[0-9]+-SNAPSHOT|<version>[0-9]+\.[0-9]+\.[0-9]+-SNAPSHOT</version>' \
    "${REPO_ROOT}/README.md" \
    "${REPO_ROOT}/docs"
# Every versioned coordinate of a module this repository publishes, in the installation docs, names the documented
# version: as group:artifact:version, and as the <version> that follows its Maven <artifactId>.
STALE_COORDINATES="$(python3 -I - "${DOCUMENTED_VERSION}" "${PUBLISHED_MODULES}" \
    "${REPO_ROOT}/README.md" "${REPO_ROOT}/docs" <<'PYTHON'
import pathlib, re, sys
version, modules, roots = sys.argv[1], sys.argv[2].split(","), sys.argv[3:]
artifact = "random-data-generator-(?:" + "|".join(map(re.escape, modules)) + ")"
patterns = [
    re.compile(r"io\.github\.frikit:(" + artifact + r"):([0-9][0-9A-Za-z.-]*)"),
    re.compile(r"<artifactId>(" + artifact + r")</artifactId>\s*<version>([^<]+)</version>"),
]
stale = set()
for root in map(pathlib.Path, roots):
    for file in [root] if root.is_file() else sorted(root.rglob("*.md")):
        text = file.read_text(encoding="utf-8")
        for pattern in patterns:
            for name, found in pattern.findall(text):
                if found != version:
                    stale.add(f"{file.name}: {name}:{found}")
print(", ".join(sorted(stale)))
PYTHON
)"
[[ -z "${STALE_COORDINATES}" ]] || fail "documentation names coordinates other than ${DOCUMENTED_VERSION}: ${STALE_COORDINATES}"

# The consumer examples default to the development line and, where they name core, to coreVersion.
for example_file in \
    "examples/java-gradle-integrations/build.gradle.kts" \
    "examples/java-maven-integrations/pom.xml" \
    "examples/java-jpms/jackson-consumer/build.gradle.kts" \
    "examples/java-jpms/junit-consumer/build.gradle.kts"; do
    grep -Fq "${DEVELOPMENT_VERSION}" "${REPO_ROOT}/${example_file}" || fail "${example_file} does not use developmentVersion ${DEVELOPMENT_VERSION}"
done
for example_file in "examples/java-gradle-integrations/build.gradle.kts" "examples/java-maven-integrations/pom.xml"; do
    grep -Fq "${CORE_VERSION}" "${REPO_ROOT}/${example_file}" || fail "${example_file} does not use coreVersion ${CORE_VERSION}"
done

for script in verify_release_rehearsal.sh verify_examples_central.sh install_core.sh; do
    [[ -x "${REPO_ROOT}/scripts/${script}" ]] || fail "scripts/${script} is not executable"
done
grep -Fq 'resumeGithubRelease=true' "${REPO_ROOT}/docs/release-runbook.md" || fail "release runbook lacks GitHub Release recovery guidance"
grep -Fq 'verify_examples_central.sh' "${REPO_ROOT}/docs/release-runbook.md" || fail "release runbook lacks Central consumer verification"

# The contributor guides name files and classes so that a reader can open them. Each name in backticks
# that looks like a repository path or a test class must still exist, so a rename or deletion fails here
# instead of leaving the guides pointing at nothing. RdgTest is the starter's test slice annotation.
CONTRIBUTOR_GUIDES=(
    "AGENTS.md"
    "docs/development/architecture.md"
    "docs/development/determinism-and-compatibility.md"
    "docs/development/testing.md"
)
SOURCE_CLASSES="$(find "${REPO_ROOT}" -path '*/build' -prune -o -path '*/src/*' -name '*.java' -print \
    | sed -E 's#.*/##; s#\.java$##' | sort -u)"
guide_names_exist() {
    local guide="$1" token
    [[ -f "${REPO_ROOT}/${guide}" ]] || fail "${guide} is missing"
    while IFS= read -r token; do
        # Placeholders such as <module>, X or a wildcard name a pattern, not a file.
        [[ "${token}" == *[\<\>\*\ ]* ]] && continue
        if [[ "${token}" =~ ^(jackson|junit|spring-boot-starter|buildSrc|scripts|docs|gradle|examples|examples-e2e|\.github)/ ]]; then
            [[ -e "${REPO_ROOT}/${token%/}" ]] || fail "${guide} names ${token}, which does not exist"
        elif [[ "${token}" =~ ^@?[A-Z][A-Za-z0-9]*Test$ && ! "${token}" =~ ^@?X[A-Z] ]]; then
            grep -Fxq "${token#@}" <<< "${SOURCE_CLASSES}" || fail "${guide} names test class ${token}, which does not exist"
        fi
    done < <(grep -oE '`[^`]+`' "${REPO_ROOT}/${guide}" | tr -d '`' | sort -u)
}
for guide in "${CONTRIBUTOR_GUIDES[@]}"; do
    guide_names_exist "${guide}"
done

echo "Documentation facts verified: ${DOCUMENTED_VERSION} release docs, ${DEVELOPMENT_VERSION} development, ${#modules[@]} modules, core ${CORE_VERSION}."
