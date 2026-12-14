#!/usr/bin/env bash
# Captura SOLO LECTURA de las tramas CAN de la radio 825X Pro por adb logcat.
# No escribe nada en la radio (no usa SendCmd/Uart*, ni settings, ni su, ni install).
# Uso: ./captura.sh [segundos]   (por defecto 120)  -> captura_AAAAMMDD_HHMMSS.log
set -u
SEG="${1:-120}"
cd "$(dirname "$0")"
ADB=(adb ${ADB_SERIAL:+-s "$ADB_SERIAL"})
"${ADB[@]}" devices | sed -n '2,$p' | grep -q 'device$' || { echo "adb no ve ningún dispositivo (¿depuración USB / adb connect?)"; exit 1; }
OUT="captura_$(date +%Y%m%d_%H%M%S).log"
echo "# $(date -Is) · ${SEG}s · solo logcat" > "$OUT"
timeout "$SEG" "${ADB[@]}" logcat -v time -T 1 2>/dev/null | grep --line-buffered -E "CanNative|Rx:|lgb|CarInfo|CAN_INFO" >> "$OUT" || true
echo "Guardado: $OUT ($(wc -l < "$OUT") líneas)"
