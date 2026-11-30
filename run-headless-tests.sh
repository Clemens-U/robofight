#!/usr/bin/env bash
# Run the JVM suites without reaching the network once the Gradle cache is provisioned.
set -euo pipefail
cd "$(dirname "$0")"

tasks=(:rf8-core:jvmTest :engine:test :fireline-engine:jvmTest)
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) exec cmd.exe //d //c gradlew.bat --offline "${tasks[@]}" ;;
    *) exec ./gradlew --offline "${tasks[@]}" ;;
esac
