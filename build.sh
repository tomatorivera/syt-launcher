#!/usr/bin/env bash
# Compila la versión de prueba ("syt dev") y la instala en el celular conectado por USB.
# Si falla, deja la salida completa en build-error.txt.
set -uo pipefail
cd "$(dirname "$0")"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
output="$(mktemp)"
trap 'rm -f "$output"' EXIT

if ./gradlew :app:installDebug --stacktrace 2>&1 | tee "$output"; then
    rm -f build-error.txt
    echo "Listo: \"syt dev\" quedó instalada en el celular."
else
    cp "$output" build-error.txt
    echo "Falló. La salida completa está en build-error.txt" >&2
    exit 1
fi
