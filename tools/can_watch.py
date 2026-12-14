#!/usr/bin/env python3 -I
"""Descubre qué posiciones de requestCarBaseInfo() cambian al actuar sobre el coche.
Lee las líneas RAW del logcat de miracle.dash (adb) y, por cada acción que pidas, muestra los índices que cambian.
Uso: tools/radio.sh logcat | python3 -I tools/can_watch.py puerta_izq puerta_dcha capo maletero ac_on temp_up ventilador
Para cada etiqueta: te pide la acción, pulsa Enter con el coche en el nuevo estado y compara con el estado anterior."""
import re, sys, threading, time

last = []
def reader():
    global last
    for line in sys.stdin:
        m = re.search(r"RAW \[([-\d, ]+)\]", line)
        if m: last = [int(x) for x in m.group(1).split(",")]
threading.Thread(target=reader, daemon=True).start()
tty = open("/dev/tty")
def snap():
    time.sleep(0.6); return list(last)
while not last: time.sleep(0.2)
print(f"Conectado: {len(last)} valores. Deja el coche en reposo y pulsa Enter para la línea base."); tty.readline()
base = snap()
for label in sys.argv[1:] or ["accion"]:
    print(f"\n[{label}] haz la acción, mantenla y pulsa Enter"); tty.readline()
    cur = snap()
    diff = [(i, base[i], cur[i]) for i in range(min(len(base), len(cur))) if base[i] != cur[i]]
    print(f"  {label}: " + (", ".join(f"[{i}] {a}→{b}" for i, a, b in diff) or "sin cambios"))
    print("  (revierte la acción y pulsa Enter)"); tty.readline(); base = snap()
