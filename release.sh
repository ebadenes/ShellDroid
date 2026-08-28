#!/usr/bin/env bash
# Build and verify the signed prodRelease AAB for Google Play. This script never uploads.
set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
readonly PROJECT_ROOT
readonly VARIANT="prodRelease"
readonly AAB_RELATIVE_PATH="app/build/outputs/bundle/${VARIANT}/app-prod-release.aab"
readonly AAB_PATH="${PROJECT_ROOT}/${AAB_RELATIVE_PATH}"
readonly KEY_ALIAS="upload"
readonly IMAGE="${SHELLDROID_BUILD_IMAGE:-shelldroid-build:dev}"

die() {
    echo "ERROR: $*" >&2
    exit 1
}

usage() {
    cat <<'EOF'
Usage:
  bash ./release.sh              Build and verify the signed prodRelease AAB.
  bash ./release.sh --verify     Verify the existing prodRelease AAB locally; no build or upload.
EOF
}

normalize_fingerprint() {
    tr -d ':[:space:]' <<<"$1" | tr '[:lower:]' '[:upper:]'
}

require_expected_certificate() {
    [[ -n "${SHELLDROID_UPLOAD_CERT_SHA256:-}" ]] || \
        die "SHELLDROID_UPLOAD_CERT_SHA256 is required"
    EXPECTED_CERT_SHA256="$(normalize_fingerprint "$SHELLDROID_UPLOAD_CERT_SHA256")"
    [[ "$EXPECTED_CERT_SHA256" =~ ^[0-9A-F]{64}$ ]] || \
        die "SHELLDROID_UPLOAD_CERT_SHA256 must be a SHA-256 certificate fingerprint"
}

run_in_image() {
    docker run --rm \
        --user "$(id -u):$(id -g)" \
        -v "${PROJECT_ROOT}:/work" \
        -w /work \
        -e HOME=/work \
        "$IMAGE" "$@"
}

certificate_fingerprint() {
    local cert_output
    cert_output="$(run_in_image keytool -printcert -jarfile "$AAB_RELATIVE_PATH")" || \
        die "could not read a signing certificate from ${AAB_RELATIVE_PATH}"

    local fingerprint
    fingerprint="$(awk '/SHA256:/{print $NF; exit}' <<<"$cert_output")"
    [[ -n "$fingerprint" ]] || die "AAB signing certificate has no SHA-256 fingerprint"
    normalize_fingerprint "$fingerprint"
}

verify_aab() {
    [[ -f "$AAB_PATH" ]] || die "${VARIANT} AAB not found at ${AAB_RELATIVE_PATH}"

    if ! unzip -Z1 "$AAB_PATH" | grep -Eq '^META-INF/[^/]+\.(RSA|DSA|EC)$'; then
        die "${AAB_RELATIVE_PATH} has no JAR signing certificate entry"
    fi

    local actual_cert_sha256
    actual_cert_sha256="$(certificate_fingerprint)"
    [[ "$actual_cert_sha256" == "$EXPECTED_CERT_SHA256" ]] || \
        die "AAB signing certificate does not match SHELLDROID_UPLOAD_CERT_SHA256"

    echo "Verified ${VARIANT} AAB: ${AAB_RELATIVE_PATH}"
    echo "AAB SHA-256: $(sha256sum "$AAB_PATH" | cut -d ' ' -f1)"
    echo "Upload certificate SHA-256: ${actual_cert_sha256}"
}

load_signing_environment() {
    [[ -f "${PROJECT_ROOT}/.env" ]] || \
        die ".env not found. Copy .env.example to .env and fill the local signing values."

    set -a
    # shellcheck disable=SC1091
    source "${PROJECT_ROOT}/.env"
    set +a

    : "${SHELLDROID_KEYSTORE:?missing in .env}"
    : "${SHELLDROID_KEYSTORE_PASS:?missing in .env}"
    : "${SHELLDROID_KEY_PASS:?missing in .env}"
    require_expected_certificate

    [[ "$SHELLDROID_KEYSTORE" != /* ]] || die "SHELLDROID_KEYSTORE must be relative to the project root"
    [[ -f "${PROJECT_ROOT}/${SHELLDROID_KEYSTORE}" ]] || \
        die "keystore not found at the configured project-relative path"
}

verify_upload_key() {
    local key_output actual_cert_sha256
    key_output="$(run_in_image keytool -list -v \
        -keystore "$SHELLDROID_KEYSTORE" \
        -storepass "$SHELLDROID_KEYSTORE_PASS" \
        -keypass "$SHELLDROID_KEY_PASS" \
        -alias "$KEY_ALIAS")" || die "keystore or upload alias validation failed"

    actual_cert_sha256="$(awk '/SHA256:/{print $NF; exit}' <<<"$key_output")"
    [[ -n "$actual_cert_sha256" ]] || die "upload key certificate has no SHA-256 fingerprint"
    actual_cert_sha256="$(normalize_fingerprint "$actual_cert_sha256")"
    [[ "$actual_cert_sha256" == "$EXPECTED_CERT_SHA256" ]] || \
        die "upload key certificate does not match SHELLDROID_UPLOAD_CERT_SHA256"
}

build_aab() {
    echo "Building signed ${VARIANT} AAB..."
    mkdir -p "${PROJECT_ROOT}/.docker-cache/gradle" "${PROJECT_ROOT}/.docker-cache/android"
    docker run --rm \
        --user "$(id -u):$(id -g)" \
        -v "${PROJECT_ROOT}:/work" \
        -v "${PROJECT_ROOT}/.docker-cache/gradle:/work/.gradle-home" \
        -v "${PROJECT_ROOT}/.docker-cache/android:/work/.android-home" \
        -w /work \
        -e GRADLE_USER_HOME=/work/.gradle-home \
        -e ANDROID_USER_HOME=/work/.android-home \
        -e ANDROID_HOME=/home/circleci/android-sdk \
        -e ANDROID_SDK_ROOT=/home/circleci/android-sdk \
        -e ANDROID_NDK_HOME=/home/circleci/android-sdk/ndk \
        -e HOME=/work \
        -e SHELLDROID_KEYSTORE \
        -e SHELLDROID_KEYSTORE_PASS \
        -e SHELLDROID_KEY_PASS \
        "$IMAGE" ./gradlew :app:bundleProdRelease
}

case "${1:-}" in
    "")
        load_signing_environment
        verify_upload_key
        build_aab
        verify_aab
        ;;
    --verify|--dry-run)
        require_expected_certificate
        verify_aab
        ;;
    --help|-h)
        usage
        ;;
    *)
        usage >&2
        exit 2
        ;;
esac
