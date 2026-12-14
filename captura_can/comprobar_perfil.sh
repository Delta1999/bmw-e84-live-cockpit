#!/usr/bin/env bash
# Tras cambiar de perfil CAN y reiniciar la radio: reconecta adb, abre la sonda (solo lectura)
# y muestra los campos distintos de 0. Uso: ./comprobar_perfil.sh [IP:puerto]
A="${1:-IP_DE_LA_RADIO:5555}"
for i in $(seq 1 40); do adb connect "$A" >/dev/null 2>&1; adb -s "$A" shell 'echo ok' 2>/dev/null | grep -q ok && break; sleep 3; done
adb -s "$A" shell 'echo ok' 2>/dev/null | grep -q ok || { echo "la radio no responde"; exit 1; }
echo "radio arriba: $(adb -s "$A" shell uptime | cut -c1-30)"
sleep 20
adb -s "$A" shell am force-stop miracle.sonda; adb -s "$A" shell am start -n miracle.sonda/.MainActivity >/dev/null; sleep 6
timeout 8 adb -s "$A" logcat -d -s MIRACLE:V 2>&1 | grep base= | tail -1 | sed 's/^.*base=//' | python3 -I -c "
import sys,ast
l=sys.stdin.read().strip(); a=ast.literal_eval(l) if l else []
print('campos != 0:', {i:v for i,v in enumerate(a) if v} or 'ninguno')"
