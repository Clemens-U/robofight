#!/usr/bin/env bash
# Build the signed Opcode Arena Free APK using an already provisioned Gradle cache.
set -euo pipefail
cd "$(dirname "$0")"

keystore=${ROBOFIGHT_KEYSTORE:-robofight.keystore}
password_file=${ROBOFIGHT_KEYSTORE_PASS_FILE:-keystore.pass}
if [[ ! -f "$keystore" ]]; then
    printf 'Release keystore missing: %s\n' "$keystore" >&2
    exit 1
fi
if [[ -z "${ROBOFIGHT_KS_PASS:-}" && ! -s "$password_file" ]]; then
    printf 'Set ROBOFIGHT_KS_PASS or provide %s\n' "$password_file" >&2
    exit 1
fi

case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) cmd.exe //d //c gradlew.bat --offline :app:assembleFreeRelease ;;
    *) ./gradlew --offline :app:assembleFreeRelease ;;
esac
cp app/build/outputs/apk/free/release/app-free-release.apk opcode-arena.apk
printf 'Built %s\n' opcode-arena.apk
