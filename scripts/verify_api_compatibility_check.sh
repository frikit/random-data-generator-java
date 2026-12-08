#!/usr/bin/env bash
# Exercises the public API check (./gradlew checkApiCompatibility) against a baseline that this build
# publishes itself, so that the path a release depends on runs before the first release sets
# apiBaselineVersion, and keeps running after it:
#  1. the build compared with itself is compatible, with no additions, in every published module;
#  2. a junit baseline that also holds a public class, under another JPMS module name, fails, and the
#     failure names both;
#  3. against that baseline, the accepted-breaks file of the development line subtracts exactly the breaks it
#     lists: on a 0.N.0-SNAPSHOT line (accepted-breaks-0.N.txt) and on a major N.0.0-SNAPSHOT line
#     (accepted-breaks-N.0.txt) the check passes only when the file lists every break and nothing else, and on
#     a 0.N.M patch line, or with the file of another line, the file itself fails the check.
#     developmentVersion is overridden on the command line, and the file is written to junit/api for the run.
# The baseline goes to a Maven repository of its own in a temporary directory, never to ~/.m2. An init script
# in that directory adds it for these invocations only: as a publishing repository, and as the only source of
# the published modules at the baseline version, so the check resolves the baseline as it resolves a release
# from Maven Central, as the external modules io.github.frikit:random-data-generator-<module>.
#
# Usage: ./scripts/verify_api_compatibility_check.sh
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLEW="${REPO_ROOT}/gradlew"
# A version that no release has, and no snapshot: the build rejects a changing module as a dependency.
BASELINE_VERSION="0.0.0-api-check"
# The module whose baseline gets the breaks, its public-API package (integrationApiPackages in build.gradle.kts)
# and its JPMS name (the Automatic-Module-Name that buildSrc/src/main/kotlin/rdg-publishing-conventions.gradle.kts
# sets).
BREAK_MODULE="junit"
REMOVED_PACKAGE="io.github.frikit.rdg.junit"
REMOVED_CLASS="RemovedSinceBaseline"
MODULE_NAME="io.github.frikit.rdg.junit"
BASELINE_MODULE_NAME="io.github.frikit.rdg.junit.baseline"

cd "${REPO_ROOT}"
"${REPO_ROOT}/scripts/require_java21.sh"
JDK_BIN="${JAVA_HOME:+${JAVA_HOME}/bin/}"

PUBLISHED_MODULES="$(awk -F= '$1 == "publishedModules" { print substr($0, index($0, "=") + 1) }' gradle.properties)"
IFS=',' read -r -a MODULES <<< "${PUBLISHED_MODULES}"
[[ " ${MODULES[*]} " == *" ${BREAK_MODULE} "* ]] ||
    { echo "FAIL: ${BREAK_MODULE} is not in publishedModules (gradle.properties): ${PUBLISHED_MODULES}" >&2; exit 1; }

# The build compared with itself makes none of the breaks that a major line or a 0.N line accepts, and the
# check reports each as stale. Such a line has a release baseline, which exercises the check on every build.
shopt -s nullglob
for module in "${MODULES[@]}"; do
    for accepted in "${module}"/api/accepted-breaks-*.txt; do
        if grep -qvE '^[[:space:]]*(#|$)' "${accepted}"; then
            echo "Skipped: ${accepted} lists accepted breaks, which a build compared with itself does not make."
            exit 0
        fi
    done
done
shopt -u nullglob

WORK="$(mktemp -d "${TMPDIR:-/tmp}/random-data-generator-api-check.XXXXXX")"
REPOSITORY="${WORK}/m2"
INIT_SCRIPT="${WORK}/api-check-baseline.init.gradle"
OUTPUT="${WORK}/check.log"
# Step 3 writes accepted-breaks files to junit/api, and moves those of every module, which may hold an empty
# file of the current line, to ${WORK}/api/<module> meanwhile; cleanup restores them and removes what the
# script wrote.
API_FILES_MOVED=false
cleanup() {
    if [[ "${API_FILES_MOVED}" == true ]]; then
        for module in "${MODULES[@]}"; do
            rm -f "${REPO_ROOT}/${module}/api"/accepted-breaks-*.txt
            for kept in "${WORK}/api/${module}"/accepted-breaks-*.txt; do
                if [[ -e "${kept}" ]]; then mv "${kept}" "${REPO_ROOT}/${module}/api/"; fi
            done
            if [[ ! -e "${WORK}/api/${module}/.existed" ]]; then rmdir "${REPO_ROOT}/${module}/api" 2>/dev/null || true; fi
        done
    fi
    rm -rf "${WORK}"
}
trap cleanup EXIT

step() { echo; echo "==> $*"; }
fail() {
    echo "FAIL: $*" >&2
    echo "Output of the last checkApiCompatibility run:" >&2
    sed 's/^/  /' "${OUTPUT}" >&2
    exit 1
}

{
    echo "// Written by scripts/verify_api_compatibility_check.sh for its own invocations."
    echo "def baselineRepository = new File('${REPOSITORY}').toURI()"
    echo "beforeSettings { settings ->"
    echo "    settings.dependencyResolutionManagement.repositories {"
    echo "        exclusiveContent {"
    echo "            forRepository { maven { name = 'apiCheckBaseline'; url = baselineRepository } }"
    echo "            filter {"
    for module in "${MODULES[@]}"; do
        echo "                includeVersion('io.github.frikit', 'random-data-generator-${module}', '${BASELINE_VERSION}')"
    done
    echo "            }"
    echo "        }"
    echo "    }"
    echo "}"
    echo "allprojects { project ->"
    echo "    project.plugins.withId('maven-publish') {"
    echo "        project.publishing.repositories.maven { name = 'apiCheckBaseline'; url = baselineRepository }"
    echo "    }"
    echo "}"
} > "${INIT_SCRIPT}"

# Runs the check of every module against the baseline in ${REPOSITORY}, with any further Gradle arguments, and
# returns its exit status; the output goes to ${OUTPUT}. --continue runs the check of each module even when
# another fails. Dependency verification is lenient for this invocation only, because the baseline was built
# here and has no reviewed checksum; verified_except_baseline then requires that nothing else lacked one.
check_api() {
    local status=0
    "${GRADLEW}" checkApiCompatibility --continue "$@" \
        -PapiBaselineVersion="${BASELINE_VERSION}" \
        --init-script "${INIT_SCRIPT}" \
        --dependency-verification lenient \
        --console=plain > "${OUTPUT}" 2>&1 || status=$?
    return "${status}"
}

verified_except_baseline() {
    local unverified
    unverified="$(grep -E '^[[:space:]]+- .+ \(.+\) from repository ' "${OUTPUT}" |
        grep -vE "\(io\.github\.frikit:random-data-generator-[a-z-]+:${BASELINE_VERSION//./\\.}\) from repository apiCheckBaseline\$" || true)"
    [[ -z "${unverified}" ]] || fail "the check resolved artifacts without a reviewed checksum besides its own baseline:
${unverified}"
}

step "Publish this build as the baseline ${BASELINE_VERSION} to a temporary Maven repository"
"${GRADLEW}" publishAllPublicationsToApiCheckBaselineRepository \
    -PreleaseVersion="${BASELINE_VERSION}" \
    --init-script "${INIT_SCRIPT}" \
    --console=plain --quiet
for module in "${MODULES[@]}"; do
    jar="${REPOSITORY}/io/github/frikit/random-data-generator-${module}/${BASELINE_VERSION}/random-data-generator-${module}-${BASELINE_VERSION}.jar"
    [[ -f "${jar}" ]] || { echo "FAIL: publishing left no ${jar}" >&2; exit 1; }
done
BASELINE_JAR="${REPOSITORY}/io/github/frikit/random-data-generator-${BREAK_MODULE}/${BASELINE_VERSION}/random-data-generator-${BREAK_MODULE}-${BASELINE_VERSION}.jar"

step "Compare the build with itself"
check_api || fail "the build is not compatible with itself"
verified_except_baseline
for module in "${MODULES[@]}"; do
    COMPATIBLE="random-data-generator-${module}: compatible with the ${BASELINE_VERSION} public API (0 additions)."
    grep -qxF "${COMPATIBLE}" "${OUTPUT}" || fail "the check did not print: ${COMPATIBLE}"
    echo "OK: ${COMPATIBLE}"
done

step "Compare the build with a ${BREAK_MODULE} baseline that has a class more and another JPMS module name"
# The baseline jar again, with a public class in the public-API package and ${BASELINE_MODULE_NAME} as its
# Automatic-Module-Name.
mkdir -p "${WORK}/classes" "${WORK}/sources/${REMOVED_PACKAGE//.//}"
(cd "${WORK}/classes" && "${JDK_BIN}jar" --extract --file "${BASELINE_JAR}")
grep -qxF "Automatic-Module-Name: ${MODULE_NAME}" <(tr -d '\r' < "${WORK}/classes/META-INF/MANIFEST.MF") ||
    { echo "FAIL: the ${BREAK_MODULE} baseline jar is not the automatic module ${MODULE_NAME}" >&2; exit 1; }
tr -d '\r' < "${WORK}/classes/META-INF/MANIFEST.MF" |
    awk -v name="${BASELINE_MODULE_NAME}" '/^Automatic-Module-Name: / { print "Automatic-Module-Name: " name; next } NF { print }' \
    > "${WORK}/MANIFEST.MF"
rm "${WORK}/classes/META-INF/MANIFEST.MF"
printf 'package %s;\n\npublic final class %s {}\n' "${REMOVED_PACKAGE}" "${REMOVED_CLASS}" \
    > "${WORK}/sources/${REMOVED_PACKAGE//.//}/${REMOVED_CLASS}.java"
"${JDK_BIN}javac" --release 17 -d "${WORK}/classes" "${WORK}/sources/${REMOVED_PACKAGE//.//}/${REMOVED_CLASS}.java"
rm -f "${BASELINE_JAR}" "${BASELINE_JAR}".md5 "${BASELINE_JAR}".sha*
"${JDK_BIN}jar" --create --file "${BASELINE_JAR}" --manifest "${WORK}/MANIFEST.MF" -C "${WORK}/classes" .

if check_api; then
    fail "the check passed although the baseline has ${REMOVED_PACKAGE}.${REMOVED_CLASS} and the module name ${BASELINE_MODULE_NAME}"
fi
verified_except_baseline
for expected in \
    "${REMOVED_PACKAGE}.${REMOVED_CLASS}: CLASS_REMOVED (breaks binary and source)" \
    "JPMS module name: ${BASELINE_MODULE_NAME} is now ${MODULE_NAME}"; do
    grep -qF "${expected}" "${OUTPUT}" || fail "the failure does not name: ${expected}"
    echo "OK: reported ${expected}"
done
for module in "${MODULES[@]}"; do
    [[ "${module}" == "${BREAK_MODULE}" ]] && continue
    COMPATIBLE="random-data-generator-${module}: compatible with the ${BASELINE_VERSION} public API (0 additions)."
    grep -qxF "${COMPATIBLE}" "${OUTPUT}" || fail "the check did not print: ${COMPATIBLE}"
done
# The breaks exactly as the failure lists them, one per line, the form an accepted-breaks file lists: the
# module name and those of the removed class (the class itself, its constructor and its superclass).
BREAKS=()
while IFS= read -r found; do
    BREAKS+=("${found}")
done < <(awk '
    / breaks the .* public API \(/ { listing = 1; next }
    listing && /To fix it/ { exit }
    listing { sub(/^[[:space:]]+/, ""); print }' "${OUTPUT}")
MODULE_NAME_BREAK=""
OTHER_BREAKS=()
for found in "${BREAKS[@]}"; do
    if [[ "${found}" == "JPMS module name: ${BASELINE_MODULE_NAME} is now ${MODULE_NAME}" ]]; then
        MODULE_NAME_BREAK="${found}"
    else
        OTHER_BREAKS+=("${found}")
    fi
done
[[ -n "${MODULE_NAME_BREAK}" ]] || fail "the failure does not list the module name on a line of its own"
[[ " ${OTHER_BREAKS[*]} " == *" ${REMOVED_PACKAGE}.${REMOVED_CLASS}: CLASS_REMOVED (breaks binary and source) "* ]] ||
    fail "the failure does not list the removed class on a line of its own"
BREAK_COUNT="${#BREAKS[@]}"
STALE_BREAK="${REMOVED_PACKAGE}.NeverInTheBaseline: CLASS_REMOVED (breaks binary and source)"

API_DIRECTORY="${REPO_ROOT}/${BREAK_MODULE}/api"
API_PATH="${BREAK_MODULE}/api"

# Writes junit/api/<file> with a header comment and the given entries, after removing every other
# accepted-breaks file of that module.
accept_breaks() {
    local file="$1"
    shift
    rm -f "${API_DIRECTORY}"/accepted-breaks-*.txt
    { echo "# Written by scripts/verify_api_compatibility_check.sh for one run of the check."; printf '%s\n' "$@"; } \
        > "${API_DIRECTORY}/${file}"
}

# Requires that the last run failed and printed the given text.
expect_failure() {
    local status="$1" expected="$2"
    [[ "${status}" -ne 0 ]] || fail "the check passed, although it should fail with: ${expected}"
    verified_except_baseline
    grep -qF "${expected}" "${OUTPUT}" || fail "the failure does not say: ${expected}"
    echo "OK: failed with ${expected}"
}

step "Accept listed breaks on a 0.N line and on a major line, and nothing else"
API_FILES_MOVED=true
for module in "${MODULES[@]}"; do
    mkdir -p "${WORK}/api/${module}"
    if [[ -d "${REPO_ROOT}/${module}/api" ]]; then
        touch "${WORK}/api/${module}/.existed"
        for kept in "${REPO_ROOT}/${module}/api"/accepted-breaks-*.txt; do
            if [[ -e "${kept}" ]]; then mv "${kept}" "${WORK}/api/${module}/"; fi
        done
    fi
done
mkdir -p "${API_DIRECTORY}"
for line in "0.2:0.2.0-SNAPSHOT" "2.0:2.0.0-SNAPSHOT"; do
    LINE="${line%%:*}"
    LINE_VERSION="${line#*:}"
    FILE="accepted-breaks-${LINE}.txt"

    echo "-- development line ${LINE_VERSION}, ${FILE}"
    accept_breaks "${FILE}" "${OTHER_BREAKS[@]}"
    status=0
    check_api -PdevelopmentVersion="${LINE_VERSION}" || status=$?
    expect_failure "${status}" "random-data-generator-${BREAK_MODULE} breaks the ${BASELINE_VERSION} public API (1 incompatible change not listed in ${API_PATH}/${FILE}):"
    grep -qF "  ${MODULE_NAME_BREAK}" "${OUTPUT}" || fail "the failure does not list the unlisted break: ${MODULE_NAME_BREAK}"
    grep -qF "If the ${LINE}.0 plan names this break, add each line above to ${API_PATH}/${FILE}" "${OUTPUT}" ||
        fail "the failure does not say how to list a break of the ${LINE}.0 plan"

    # Indented, as a failure prints them: the check trims each entry.
    accept_breaks "${FILE}" "${BREAKS[@]/#/  }"
    check_api -PdevelopmentVersion="${LINE_VERSION}" || fail "the check rejected breaks that ${API_PATH}/${FILE} lists"
    verified_except_baseline
    ACCEPTED="random-data-generator-${BREAK_MODULE}: compatible with the ${BASELINE_VERSION} public API (0 additions; ${BREAK_COUNT} accepted breaks in ${API_PATH}/${FILE})."
    grep -qxF "${ACCEPTED}" "${OUTPUT}" || fail "the check did not print: ${ACCEPTED}"
    echo "OK: ${ACCEPTED}"

    accept_breaks "${FILE}" "${BREAKS[@]}" "${STALE_BREAK}"
    status=0
    check_api -PdevelopmentVersion="${LINE_VERSION}" || status=$?
    expect_failure "${status}" "${API_PATH}/${FILE} lists 1 break that random-data-generator-${BREAK_MODULE} no longer makes"
    grep -qF "  ${STALE_BREAK}" "${OUTPUT}" || fail "the failure does not list the stale entry: ${STALE_BREAK}"
done

# A 0.N.M patch line, a minor line from 1.0.0 on and 0.0.0 accept no break, so any accepted-breaks file fails;
# another 0.N line rejects the file of 0.2.
for line_version in 0.2.1-SNAPSHOT 2.1.0-SNAPSHOT 0.0.0-SNAPSHOT; do
    echo "-- development line ${line_version}, accepted-breaks-0.2.txt"
    accept_breaks accepted-breaks-0.2.txt "${BREAKS[@]}"
    status=0
    check_api -PdevelopmentVersion="${line_version}" || status=$?
    expect_failure "${status}" "${API_PATH}/accepted-breaks-0.2.txt exists, but the development line ${line_version} is neither a major N.0.0-SNAPSHOT nor a 0.N.0-SNAPSHOT"
done
echo "-- development line 0.3.0-SNAPSHOT, accepted-breaks-0.2.txt"
status=0
check_api -PdevelopmentVersion=0.3.0-SNAPSHOT || status=$?
expect_failure "${status}" "${API_PATH}/accepted-breaks-0.2.txt does not belong to the development line 0.3.0-SNAPSHOT, whose accepted breaks are in ${API_PATH}/accepted-breaks-0.3.txt"

echo
echo "Public API check verified: it resolves a published baseline, accepts an unchanged API, reports a removed class and a changed JPMS module name, and accepts exactly the breaks that the accepted-breaks file of a 0.N or major development line lists."
