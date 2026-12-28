#!/usr/bin/env sh
# DYNAMICGLASS_BOOTSTRAP: creates the official Gradle Wrapper on first use.
set -eu

GRADLE_VERSION="8.13"
DIST_NAME="gradle-${GRADLE_VERSION}-bin"
DIST_URL="https://services.gradle.org/distributions/${DIST_NAME}.zip"
DIST_SHA256="20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78"
SCRIPT_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
GRADLE_USER_HOME="${GRADLE_USER_HOME:-${HOME:-$SCRIPT_DIR}/.gradle}"
DIST_DIR="${GRADLE_USER_HOME}/wrapper/dists/${DIST_NAME}/dynamicglass"
GRADLE_HOME="${DIST_DIR}/gradle-${GRADLE_VERSION}"

if [ ! -x "${GRADLE_HOME}/bin/gradle" ]; then
    mkdir -p "${DIST_DIR}"
    ZIP_TMP="${DIST_DIR}/${DIST_NAME}.zip.tmp.$$"
    trap 'rm -f "${ZIP_TMP}"' EXIT HUP INT TERM

    DOWNLOADED=0
    if command -v curl >/dev/null 2>&1; then
        for URL in "https://downloads.gradle.org/distributions/${DIST_NAME}.zip" "${DIST_URL}"; do
            echo "Downloading verified Gradle distribution from ${URL}"
            if curl --fail --location --retry 3 --retry-all-errors --retry-delay 2 \
                --connect-timeout 20 --max-time 600 --output "${ZIP_TMP}" "${URL}"; then
                DOWNLOADED=1
                break
            fi
            rm -f "${ZIP_TMP}"
        done
    elif command -v wget >/dev/null 2>&1; then
        for URL in "https://downloads.gradle.org/distributions/${DIST_NAME}.zip" "${DIST_URL}"; do
            echo "Downloading verified Gradle distribution from ${URL}"
            if wget --tries=3 --timeout=30 --output-document="${ZIP_TMP}" "${URL}"; then
                DOWNLOADED=1
                break
            fi
            rm -f "${ZIP_TMP}"
        done
    else
        echo "Error: curl or wget is required to bootstrap Gradle." >&2
        exit 1
    fi
    if [ "${DOWNLOADED}" -ne 1 ]; then
        echo "Error: unable to download the Gradle distribution from either official endpoint." >&2
        exit 1
    fi

    if command -v sha256sum >/dev/null 2>&1; then
        ACTUAL_SHA256="$(sha256sum "${ZIP_TMP}" | awk '{print $1}')"
    elif command -v shasum >/dev/null 2>&1; then
        ACTUAL_SHA256="$(shasum -a 256 "${ZIP_TMP}" | awk '{print $1}')"
    else
        echo "Error: sha256sum or shasum is required to verify Gradle." >&2
        exit 1
    fi

    if [ "${ACTUAL_SHA256}" != "${DIST_SHA256}" ]; then
        echo "Error: Gradle distribution checksum mismatch." >&2
        echo "Expected: ${DIST_SHA256}" >&2
        echo "Actual:   ${ACTUAL_SHA256}" >&2
        exit 1
    fi

    if ! command -v unzip >/dev/null 2>&1; then
        echo "Error: unzip is required to extract Gradle." >&2
        exit 1
    fi
    unzip -q "${ZIP_TMP}" -d "${DIST_DIR}"
    rm -f "${ZIP_TMP}"
    trap - EXIT HUP INT TERM
fi

WRAPPER_JAR="${SCRIPT_DIR}/gradle/wrapper/gradle-wrapper.jar"
BOOTSTRAPPED=0
if [ ! -f "${WRAPPER_JAR}" ] || grep -q 'DYNAMICGLASS_BOOTSTRAP' "${SCRIPT_DIR}/gradlew"; then
    BOOTSTRAPPED=1
    "${GRADLE_HOME}/bin/gradle" -p "${SCRIPT_DIR}" wrapper \
        --gradle-version "${GRADLE_VERSION}" \
        --distribution-type bin \
        --gradle-distribution-sha256-sum "${DIST_SHA256}"
fi

if [ "${BOOTSTRAPPED}" -eq 1 ]; then
    exec "${GRADLE_HOME}/bin/gradle" -p "${SCRIPT_DIR}" "$@"
fi
exec "${SCRIPT_DIR}/gradlew" "$@"
