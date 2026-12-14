#!/usr/bin/env bash
set -euo pipefail

TOKEN_FILE="${HOME}/.config/ops-agent/jetbrains/token"
if [[ ! -f "${TOKEN_FILE}" ]]; then
    echo "PENDING(owner) token file missing: ~/.config/ops-agent/jetbrains/token"
    exit 3
fi

if [[ -z "${JAVA_HOME:-}" && -d "${HOME}/.local/share/jdk/jdk-21.0.13.1+2" ]]; then
    export JAVA_HOME="${HOME}/.local/share/jdk/jdk-21.0.13.1+2"
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${SCRIPT_DIR}"

./gradlew --no-daemon test buildPlugin verifyPlugin
./gradlew --no-daemon publishPlugin
