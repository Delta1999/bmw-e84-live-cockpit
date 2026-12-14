#!/usr/bin/env bash
# Utilidades de solo lectura para la radio por adb wifi. Uso: tools/radio.sh <comando> [IP:PUERTO]
#   info     modelo, Android, resolución, paquetes de la radio y de miracle
#   pull     copia MainUI.apk y servicios de CAN a tools/out/ (para buscar puertas y clima)
#   logcat   sigue las líneas RAW de miracle.dash (entrada de can_watch.py)
set -euo pipefail
cd "$(dirname "$0")"; mkdir -p out
cmd=${1:-info}; dev=${2:-IP_DE_LA_RADIO:5555}
adb connect "$dev" >/dev/null; A=(adb -s "$dev")
case $cmd in
  info)
    "${A[@]}" shell 'getprop ro.product.model; getprop ro.build.version.release; wm size; wm density'
    "${A[@]}" shell pm list packages | grep -i "ts\.\|miracle\|zmyt" || true
    "${A[@]}" shell dumpsys package miracle.dash | grep -i "versionName\|granted=true" || echo "miracle.dash no instalada" ;;
  pull)
    p=$("${A[@]}" shell pm path com.ts.MainUI | head -1 | cut -d: -f2 | tr -d '\r')
    "${A[@]}" pull "$p" out/MainUI.apk && ls -l out/MainUI.apk ;;
  logcat)
    "${A[@]}" logcat -v time -s MIRACLE_DASH:I ;;
  *) echo "comando desconocido: $cmd"; exit 1 ;;
esac
