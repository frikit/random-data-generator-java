#!/usr/bin/env bash
# Verifies JPMS module boundaries across every published jar:
#  - each jar declares a module identity (module-info.class or Automatic-Module-Name);
#  - module names are unique;
#  - no package is split across two published jars, or between one of them and random-data-generator-core.
# The module list comes from `publishedModules` in gradle.properties; core is the coreVersion jar that the build
# uses: for a release the one from Maven Central in the Gradle cache, and for a development build the one that
# scripts/install_core.sh installed to Maven local.
set -euo pipefail

cd "$(dirname "$0")/.."

gradle_property() {
    awk -F= -v key="$1" '$1 == key { print substr($0, index($0, "=") + 1) }' gradle.properties
}

DEVELOPMENT_VERSION="$(gradle_property developmentVersion)"
PUBLISHED_MODULES="$(gradle_property publishedModules)"
CORE_VERSION="$(gradle_property coreVersion)"
if [[ -z "${DEVELOPMENT_VERSION}" || -z "${PUBLISHED_MODULES}" ]]; then
    echo "FAIL: gradle.properties must define developmentVersion and publishedModules" >&2
    exit 1
fi

MODULES=()
IFS=',' read -r -a published <<< "${PUBLISHED_MODULES}"
for module in "${published[@]}"; do
    [[ "${module}" == "bom" ]] || MODULES+=("${module}")
done

GRADLEW=./gradlew
if [[ -n "${JAVA_HOME:-}" ]]; then
    export JAVA_HOME
fi

echo "Assembling published jars..."
jar_tasks=()
for module in "${MODULES[@]}"; do
    jar_tasks+=(":${module}:jar")
done
"${GRADLEW}" --quiet "${jar_tasks[@]}"

WORKDIR=$(mktemp -d)
trap 'rm -rf "${WORKDIR}"' EXIT

PACKAGES_FILE="${WORKDIR}/packages.txt"
NAMES_FILE="${WORKDIR}/names.txt"
: > "${PACKAGES_FILE}"
: > "${NAMES_FILE}"

CORE_JAR="random-data-generator-core-${CORE_VERSION}.jar"
if [[ "${CORE_VERSION}" == *-dev.* ]]; then
    CORE_JAR_PATH="${HOME}/.m2/repository/io/github/frikit/random-data-generator-core/${CORE_VERSION}/${CORE_JAR}"
else
    CORE_JAR_PATH="$(find "${GRADLE_USER_HOME:-${HOME}/.gradle}/caches/modules-2/files-2.1/io.github.frikit/random-data-generator-core/${CORE_VERSION}" \
        -name "${CORE_JAR}" -print -quit 2>/dev/null || true)"
fi

fail=0
for module in "${MODULES[@]}" core; do
    # Select the jar for the current development version; build/libs can hold stale release jars.
    if [[ "${module}" == core ]]; then
        jar_path="${CORE_JAR_PATH}"
    else
        jar_path="${module}/build/libs/${module}-${DEVELOPMENT_VERSION}.jar"
    fi
    if [[ ! -f "${jar_path}" ]]; then
        echo "FAIL: no jar found for ${module} at ${jar_path}" >&2
        fail=1
        continue
    fi

    # Search captured output instead of piping into `grep -q`: under pipefail an early-exiting
    # reader turns the writer's SIGPIPE into a pipeline failure even when the pattern matched.
    listing=$(unzip -l "${jar_path}")

    module_name=""
    if grep -q 'module-info\.class$' <<< "${listing}"; then
        jar_tool="${JAVA_HOME:+${JAVA_HOME}/bin/}jar"
        module_name=$("${jar_tool}" --describe-module --file "${jar_path}" \
            | awk 'NR==1 {print $1}' | cut -d@ -f1)
        identity="module-info"
    else
        manifest=$(unzip -p "${jar_path}" META-INF/MANIFEST.MF)
        module_name=$(printf '%s\n' "${manifest}" | tr -d '\r' \
            | awk -F': ' '/^Automatic-Module-Name/ {print $2}')
        identity="Automatic-Module-Name"
    fi
    if [[ -z "${module_name}" ]]; then
        echo "FAIL: ${module} jar has neither module-info.class nor Automatic-Module-Name" >&2
        fail=1
        continue
    fi
    echo "OK: ${module} -> ${module_name} (${identity})"
    echo "${module_name} ${module}" >> "${NAMES_FILE}"

    # Packages of every class outside META-INF/ (versioned classes included in their base package).
    awk -v module="${module}" '
        $4 ~ /\.class$/ && $4 !~ /(^|\/)module-info\.class$/ && $4 !~ /^META-INF\// {
            package = $4
            sub(/\/[^\/]*\.class$/, "", package)
            print package " " module
        }
    ' <<< "${listing}" | sort -u >> "${PACKAGES_FILE}"
done

duplicate_names=$(awk '{print $1}' "${NAMES_FILE}" | sort | uniq -d)
if [[ -n "${duplicate_names}" ]]; then
    echo "FAIL: duplicate module names:" >&2
    echo "${duplicate_names}" >&2
    fail=1
fi

split_packages=$(sort -u "${PACKAGES_FILE}" | awk '{print $1}' | sort | uniq -d)
if [[ -n "${split_packages}" ]]; then
    echo "FAIL: packages split across published jars:" >&2
    for pkg in ${split_packages}; do
        awk -v package="${pkg}" '$1 == package' "${PACKAGES_FILE}" | sort -u >&2
    done
    fail=1
fi

if [[ ${fail} -ne 0 ]]; then
    echo "Module boundary verification FAILED" >&2
    exit 1
fi
echo "Module boundary verification passed: unique module identities, no split packages."
