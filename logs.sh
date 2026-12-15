#!/usr/bin/env bash
# Muestra en vivo los mensajes de la app que salen por logcat, con el celular conectado por USB.
# Además de los de la app, muestra los errores de AndroidRuntime: los crashes de cualquier app del celular,
# no solo de esta. Sirven para ver un cierre que ocurra antes de que arranque el log propio.
# Si hay más de un dispositivo conectado, elegí uno con ANDROID_SERIAL=<serial> ./logs.sh
# Uso: ./logs.sh [--daily] [-o archivo]
set -uo pipefail

usage() {
    cat <<'USAGE'
Uso: ./logs.sh [--daily] [-o archivo]

  --daily       muestra la versión diaria (tag "syt") en vez de la de prueba (tag "syt-dev")
  -o archivo    además de mostrarlo, guarda lo que se muestra en ese archivo
  -h, --help    muestra esta ayuda
USAGE
}

# Los tags son el LOG_TAG de cada versión en app/build.gradle.kts.
tag="syt-dev"
output=""
while [ $# -gt 0 ]; do
    case "$1" in
        --daily)
            tag="syt"
            ;;
        -o)
            if [ $# -lt 2 ]; then
                echo "Falta el nombre del archivo después de -o." >&2
                usage >&2
                exit 2
            fi
            output="$2"
            shift
            ;;
        -h | --help)
            usage
            exit 0
            ;;
        *)
            echo "Opción desconocida: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
    shift
done

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"

if ! command -v adb >/dev/null 2>&1; then
    echo "No encuentro adb. Instalá las platform-tools del Android SDK o definí ANDROID_HOME." >&2
    exit 1
fi

# Una sola conexión: con más de un dispositivo hay que elegir uno con ANDROID_SERIAL (adb lo respeta).
devices="$(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')"
if [ -n "${ANDROID_SERIAL:-}" ]; then
    if ! grep -qx -- "$ANDROID_SERIAL" <<<"$devices"; then
        echo "El dispositivo $ANDROID_SERIAL (ANDROID_SERIAL) no está conectado. Revisá con: adb devices" >&2
        exit 1
    fi
else
    count="$(grep -c . <<<"$devices")"
    if [ "$count" -eq 0 ]; then
        echo "No hay ningún celular conectado. Conectalo por USB, aceptá el aviso de depuración y revisá con: adb devices" >&2
        exit 1
    elif [ "$count" -gt 1 ]; then
        echo "Hay más de un dispositivo conectado:" >&2
        sed 's/^/  /' <<<"$devices" >&2
        echo "Elegí uno con: ANDROID_SERIAL=<serial> ./logs.sh" >&2
        exit 1
    fi
fi

logcat=(adb logcat -v time -s "$tag:V" "AndroidRuntime:E")

echo "Mostrando los mensajes con tag \"$tag\" y los errores de AndroidRuntime de cualquier app. Ctrl+C para salir."
if [ -n "$output" ]; then
    echo "También se guardan en $output"
    "${logcat[@]}" | tee "$output"
else
    "${logcat[@]}"
fi
