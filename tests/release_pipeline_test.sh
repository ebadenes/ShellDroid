#!/usr/bin/env bash
# Script-level checks for the local-only prodRelease validation path.
set -euo pipefail

readonly MATCHING_FINGERPRINT="0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF"
ROOT="$(mktemp -d)"
readonly ROOT
trap 'rm -rf "$ROOT"' EXIT

fail() {
    echo "FAIL: $*" >&2
    exit 1
}

expect_failure() {
    if "$@" >"$ROOT/output" 2>&1; then
        fail "expected command to fail: $*"
    fi
}

mkdir -p "$ROOT/app/build/outputs/bundle/prodRelease" "$ROOT/bin" "$ROOT/META-INF"
cp release.sh "$ROOT/release.sh"
chmod +x "$ROOT/release.sh"
printf 'certificate' >"$ROOT/META-INF/UPLOAD.RSA"
TEST_ROOT="$ROOT" python3 - <<'PY'
import os
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

root = Path(os.environ["TEST_ROOT"])
with ZipFile(root / "app/build/outputs/bundle/prodRelease/app-prod-release.aab", "w", ZIP_DEFLATED) as bundle:
    bundle.write(root / "META-INF/UPLOAD.RSA", "META-INF/UPLOAD.RSA")
PY

cat >"$ROOT/bin/docker" <<EOF
#!/usr/bin/env bash
printf 'Certificate fingerprints:\n         SHA256: ${MATCHING_FINGERPRINT}\n'
EOF
chmod +x "$ROOT/bin/docker"

expect_failure env PATH="$ROOT/bin:$PATH" "$ROOT/release.sh" --verify
expect_failure env SHELLDROID_UPLOAD_CERT_SHA256="${MATCHING_FINGERPRINT/A/B}" \
    PATH="$ROOT/bin:$PATH" "$ROOT/release.sh" --verify

output="$(env SHELLDROID_KEYSTORE_PASS=never-logged \
    SHELLDROID_UPLOAD_CERT_SHA256="$MATCHING_FINGERPRINT" \
    PATH="$ROOT/bin:$PATH" "$ROOT/release.sh" --dry-run)"
[[ "$output" == *"Verified prodRelease AAB"* ]] || fail "verification did not report the prodRelease artifact"
[[ "$output" != *"never-logged"* ]] || fail "verification logged a signing secret"

grep -Fq ':app:bundleProdRelease' release.sh || fail "build task is not prodRelease"
grep -Fq 'readonly VARIANT="prodRelease"' release.sh || fail "release variant is not prodRelease"
grep -Fq 'bundle/${VARIANT}/app-prod-release.aab' release.sh || fail "AAB path is not derived from prodRelease"
echo "PASS: release pipeline validation"
