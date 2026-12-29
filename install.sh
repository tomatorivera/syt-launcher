#!/usr/bin/env bash
# Baja el último Release de GitHub (la versión diaria, "SaveYourTime L") y lo instala en el celular conectado por USB.
set -euo pipefail
cd "$(dirname "$0")"

dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT

tag="$(gh release view --json tagName --jq .tagName)"
echo "Bajando $tag..."
gh release download "$tag" --pattern '*.apk' --dir "$dir"
adb install -r "$dir"/*.apk
echo "Listo: \"SaveYourTime L\" $tag quedó instalada en el celular."
