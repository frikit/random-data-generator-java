#!/bin/bash
# Run the local quality gate: a core development build if coreVersion names one, formatting and license headers, documentation checks,
# compilation, module boundaries, public API compatibility and a self-test of its check, release SBOMs,
# Javadoc, tests, and the coverage floor of each module.
# Usage: ./scripts/pre_commit_check.sh [--fast]
#   --fast  Iteration mode: reuse up-to-date test results instead of forcing a rerun, and skip
#           SBOM validation and the self-test of the public API check. Run the full gate before pushing.
# Exit code: 0 = all passed, non-zero = something failed.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLEW="${REPO_ROOT}/gradlew"
FAST=false

for arg in "$@"; do
    case "${arg}" in
        --fast) FAST=true ;;
        -h|--help)
            sed -n '2,8p' "${BASH_SOURCE[0]}"
            exit 0
            ;;
        *)
            echo "Unknown option: ${arg}" >&2
            echo "Usage: $0 [--fast]" >&2
            exit 2
            ;;
    esac
done

cd "${REPO_ROOT}"

# ── Helpers ───────────────────────────────────────────────────────────────────

GREEN="\033[0;32m"
RED="\033[0;31m"
RESET="\033[0m"

PASS="${GREEN}[PASS]${RESET}"
FAIL="${RED}[FAIL]${RESET}"

step() { echo; echo "==> $*"; }
ok()   { echo -e "${PASS} $*"; }
fail() { echo -e "${FAIL} $*"; }
skip() { echo; echo "==> Skipped in --fast mode: $*"; }

# ── Steps ─────────────────────────────────────────────────────────────────────

if [ "${FAST}" = true ]; then
    echo "Fast mode: reusing up-to-date test results; skipping SBOM validation and the self-test of the public API check."
fi

step "Verify Java runtime"
if "${REPO_ROOT}/scripts/require_java21.sh"; then
    ok "Java runtime is 21+"
else
    fail "Java runtime check failed"
    exit 1
fi

step "Install random-data-generator-core at coreRevision if coreVersion names a development build"
if "${REPO_ROOT}/scripts/install_core.sh"; then
    ok "Core is ready: a release from Maven Central, or the development build of coreRevision"
else
    fail "Installing the core development build failed"
    exit 1
fi

step "Apply code formatting and license headers (spotlessApply)"
if "${GRADLEW}" spotlessApply --quiet; then
    ok "Formatting applied"
else
    fail "spotlessApply failed"
    exit 1
fi

step "Verify formatting and license headers (spotlessCheck)"
if "${GRADLEW}" spotlessCheck --quiet; then
    ok "Formatting OK"
else
    fail "spotlessCheck failed — run ./gradlew spotlessApply and re-check"
    exit 1
fi

step "Format markdown documentation"
if "${GRADLEW}" spotlessMarkdownApply --quiet; then
    ok "Markdown formatted"
else
    fail "Markdown formatting failed"
    exit 1
fi

step "Verify markdown documentation"
if "${GRADLEW}" spotlessMarkdownCheck --quiet; then
    ok "Markdown OK"
else
    fail "Markdown check failed — run ./gradlew spotlessMarkdownApply and re-check"
    exit 1
fi

step "Verify repository Markdown links"
if bash "${REPO_ROOT}/scripts/verify_markdown_links.sh"; then
    ok "Repository Markdown links OK"
else
    fail "Repository Markdown link verification failed"
    exit 1
fi

step "Verify documentation facts"
if bash "${REPO_ROOT}/scripts/verify_documentation_facts.sh"; then
    ok "Documentation facts OK"
else
    fail "Documentation facts verification failed"
    exit 1
fi

step "Verify pinned build inputs"
if bash "${REPO_ROOT}/scripts/verify_build_input_pins.sh"; then
    ok "Build inputs are immutable or checksum-verified"
else
    fail "Build input pin verification failed"
    exit 1
fi

step "Compile all modules"
if "${GRADLEW}" classes testClasses --quiet; then
    ok "Compilation OK"
else
    fail "Compilation failed"
    exit 1
fi

step "Verify module boundaries"
if bash "${REPO_ROOT}/scripts/verify_module_boundaries.sh"; then
    ok "Module identities are unique and no package is split"
else
    fail "Module boundary verification failed"
    exit 1
fi

API_BASELINE_VERSION="$(awk -F= '$1 == "apiBaselineVersion" { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/gradle.properties")"
if [[ -z "${API_BASELINE_VERSION}" ]]; then
    step "Verify public API compatibility"
    echo "  Skipped: no release yet, so there is no released public API to check (apiBaselineVersion is empty)."
# --continue reports every module that breaks the baseline, not only the first.
elif step "Verify public API compatibility with ${API_BASELINE_VERSION}" \
    && "${GRADLEW}" checkApiCompatibility --continue --quiet; then
    ok "Public API keeps every ${API_BASELINE_VERSION} declaration compatible"
else
    fail "Public API compatibility failed — see the changes listed above and build/reports/api-compatibility"
    exit 1
fi

# The check above compares nothing before the first release, and afterwards never meets a break. This runs it
# against a baseline published to a temporary repository: once unchanged, once with a class and a JPMS module
# name that the junit module lacks, and then with the accepted-breaks files of 0.N, major, patch and minor
# development lines.
if [ "${FAST}" = true ]; then
    skip "self-test of the public API check"
else
    step "Verify that the public API check resolves a published baseline and reports a break"
    if bash "${REPO_ROOT}/scripts/verify_api_compatibility_check.sh"; then
        ok "The public API check accepts an unchanged API, reports a removed class and a changed JPMS module name, and accepts only the listed breaks of a 0.N or major line"
    else
        fail "The public API check does not work against a published baseline — see the output above"
        exit 1
    fi
fi

if [ "${FAST}" = true ]; then
    skip "release SBOM generation and validation"
else
    step "Generate and validate release SBOMs"
    if "${GRADLEW}" verifyReleaseSboms --quiet; then
        ok "Release SBOMs are valid"
    else
        fail "Release SBOM validation failed — see build/reports/sbom"
        exit 1
    fi
fi

step "Validate Javadoc of the published modules (check for broken links and missing docs)"
if "${GRADLEW}" :jackson:javadoc :junit:javadoc :spring-boot-starter:javadoc --quiet; then
    ok "Javadoc validation passed"
else
    fail "Javadoc validation failed — see <module>/build/docs/javadoc/index.html"
    exit 1
fi

step "Run tests with coverage report"
TEST_ARGS=(test)
if [ "${FAST}" = false ]; then
    TEST_ARGS+=(--rerun)
fi
TEST_ARGS+=(--quiet)
TEST_START=$(date +%s)
if "${GRADLEW}" "${TEST_ARGS[@]}"; then
    TEST_END=$(date +%s)
    TEST_SECS=$(( TEST_END - TEST_START ))
    TEST_MINS=$(( TEST_SECS / 60 ))
    TEST_SECS=$(( TEST_SECS % 60 ))
    ok "Tests passed (${TEST_MINS}m ${TEST_SECS}s)"
else
    TEST_END=$(date +%s)
    TEST_SECS=$(( TEST_END - TEST_START ))
    TEST_MINS=$(( TEST_SECS / 60 ))
    TEST_SECS=$(( TEST_SECS % 60 ))
    fail "Tests failed after ${TEST_MINS}m ${TEST_SECS}s — see <module>/build/reports/tests/test/index.html"
    exit 1
fi

step "Enforce the coverage floor of each module (build.gradle.kts, coverageFloors)"
COVERAGE_OK=0
"${GRADLEW}" jacocoTestCoverageVerification --quiet && COVERAGE_OK=1 || true

# ── Coverage report — always printed ──────────────────────────────────────────

step "Coverage report"
PUBLISHED_MODULES="$(awk -F= '$1 == "publishedModules" { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/gradle.properties")"
printf "%-22s %8s   %8s\n" "MODULE" "LINE%" "BRANCH%"
printf '─%.0s' {1..42}; echo ""
IFS=',' read -r -a coverage_modules <<< "${PUBLISHED_MODULES}"
for module in "${coverage_modules[@]}"; do
    CSV="${REPO_ROOT}/${module}/build/reports/jacoco/test/jacocoTestReport.csv"
    if [[ ! -f "${CSV}" ]]; then
        printf "%-22s %8s   %8s\n" "${module}" "no data" "no data"
        continue
    fi
    awk -F',' -v module="${module}" '
NR == 1 { next }
{ lm += $8+0; lc += $9+0; bm += $6+0; bc += $7+0 }
END {
    l = lm + lc; b = bm + bc
    printf "%-22s %7.1f%%   %7.1f%%\n", module, (l > 0 ? lc * 100 / l : 100), (b > 0 ? bc * 100 / b : 100)
}' "${CSV}"
done

# ── Summary ───────────────────────────────────────────────────────────────────

echo
if [ "${COVERAGE_OK}" -eq 1 ] && [ "${FAST}" = true ]; then
    ok "Coverage floors met"
    echo -e "${GREEN}============================================"
    echo -e " Fast checks passed. Run the full gate"
    echo -e " (without --fast) before pushing."
    echo -e "============================================${RESET}"
elif [ "${COVERAGE_OK}" -eq 1 ]; then
    ok "Coverage floors met"
    echo -e "${GREEN}============================================"
    echo -e " All pre-commit checks passed. Safe to commit."
    echo -e "============================================${RESET}"
else
    fail "Coverage below a module's floor — see <module>/build/reports/jacoco/test/html/index.html"
    exit 1
fi
