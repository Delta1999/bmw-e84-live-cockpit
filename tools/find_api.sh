#!/usr/bin/env bash
# Lista los métodos de puertas/clima/aire que declara MainUI.apk (tras tools/radio.sh pull). Solo lectura.
set -euo pipefail
cd "$(dirname "$0")"
BT=~/Android/Sdk/build-tools/36.0.0; d=out/dex; rm -rf "$d"; mkdir -p "$d"
unzip -q -o out/MainUI.apk 'classes*.dex' -d "$d"
for f in "$d"/classes*.dex; do "$BT/dexdump" "$f"; done | grep -iE "name +: '(request|get|is)[A-Za-z]*(Door|Air|Cond|Climate|Hvac|Ac[A-Z]|Fan|Wind|Seat|Temp)[A-Za-z]*'" | sort -u
