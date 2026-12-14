#!/usr/bin/env bash
# Compila las fuentes + Check contra android.jar y lo ejecuta (solo lógica pura).
set -euo pipefail
cd "$(dirname "$0")"; JAR=~/Android/Sdk/platforms/android-36/android.jar
rm -rf out/test && mkdir -p out/test
javac --release 11 -cp "$JAR" -d out/test src/miracle/dash/*.java test/miracle/dash/Check.java 2>&1 | grep -v '^warning\|^Note' || true
java -cp "out/test:$JAR" miracle.dash.Check
