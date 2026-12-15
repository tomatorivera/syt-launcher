#!/usr/bin/env bash
# Rescata el celular si la app lo deja inutilizable, usando solo adb (no depende de que la app funcione):
#   1. Desactiva el servicio de accesibilidad de esta app (diaria y de prueba), sin tocar los de otras apps.
#   2. Vuelve a poner el launcher de Motorola como pantalla de inicio.
# No desinstala la app, no la detiene y no borra datos. Se puede correr las veces que haga falta.
# Si hay más de un dispositivo conectado, elegí uno con ANDROID_SERIAL=<serial> ./rescue.sh
set -uo pipefail

app_packages=("tomatorivera.syt.launcher" "tomatorivera.syt.launcher.dev")
motorola_launcher="com.motorola.launcher3"
services_key="enabled_accessibility_services"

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
        echo "Elegí uno con: ANDROID_SERIAL=<serial> ./rescue.sh" >&2
        exit 1
    fi
fi

# adb une los argumentos y el shell del celular los vuelve a interpretar (un "$" o un espacio se rompería),
# así que cada valor va entre comillas simples para ese shell.
remote_quote() {
    printf "'%s'" "${1//\'/\'\\\'\'}"
}

failed=0

# --- Accesibilidad ---
if ! current="$(adb shell settings get secure "$services_key" | tr -d '\r'; exit "${PIPESTATUS[0]}")"; then
    echo "Accesibilidad: no pude leer la lista de servicios activos, no se cambió nada." >&2
    failed=1
else
    [ "$current" = "null" ] && current=""

    kept=()
    removed=()
    IFS=':' read -r -a entries <<<"$current"
    for entry in "${entries[@]+"${entries[@]}"}"; do
        [ -z "$entry" ] && continue
        package="${entry%%/*}"
        is_ours=0
        for app_package in "${app_packages[@]}"; do
            [ "$package" = "$app_package" ] && is_ours=1
        done
        if [ "$is_ours" -eq 1 ]; then
            removed+=("$entry")
        else
            kept+=("$entry")
        fi
    done

    if [ "${#removed[@]}" -eq 0 ]; then
        echo "Accesibilidad: no había servicios de esta app activos, no se cambió nada."
    elif [ "${#kept[@]}" -eq 0 ]; then
        if adb shell settings delete secure "$services_key" >/dev/null && adb shell settings put secure accessibility_enabled 0 >/dev/null; then
            echo "Accesibilidad: se desactivó ${removed[*]} y no quedaban otros servicios, así que se apagó la accesibilidad."
        else
            echo "Accesibilidad: no se pudo desactivar ${removed[*]}." >&2
            failed=1
        fi
    else
        remaining="$(IFS=':'; echo "${kept[*]}")"
        if adb shell "settings put secure $services_key $(remote_quote "$remaining")" >/dev/null; then
            echo "Accesibilidad: se desactivó ${removed[*]}. Siguen activos: ${kept[*]}."
        else
            echo "Accesibilidad: no se pudo desactivar ${removed[*]}." >&2
            failed=1
        fi
    fi
fi

# --- App instalada ---
if installed="$(adb shell pm list packages | tr -d '\r'; exit "${PIPESTATUS[0]}")"; then
    for app_package in "${app_packages[@]}"; do
        if ! grep -qx "package:$app_package" <<<"$installed"; then
            echo "App: $app_package no está instalada en el celular."
        fi
    done
else
    echo "App: no pude leer la lista de apps instaladas." >&2
    failed=1
fi

# --- Launcher ---
if ! launcher_packages="$(adb shell pm list packages "$motorola_launcher" | tr -d '\r'; exit "${PIPESTATUS[0]}")"; then
    echo "Launcher: no pude revisar si $motorola_launcher está instalado, no se cambió el inicio." >&2
    failed=1
elif ! grep -qx "package:$motorola_launcher" <<<"$launcher_packages"; then
    echo "Launcher: $motorola_launcher no está instalado, no se cambió el inicio." >&2
    failed=1
elif adb shell cmd role add-role-holder --user 0 android.app.role.HOME "$motorola_launcher" >/dev/null; then
    echo "Launcher: el inicio quedó en el launcher de Motorola ($motorola_launcher)."
else
    echo "Launcher: no se pudo poner $motorola_launcher como inicio." >&2
    failed=1
fi

echo "No se desinstaló la app ni se borraron datos."
exit "$failed"
