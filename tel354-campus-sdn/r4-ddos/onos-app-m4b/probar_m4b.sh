#!/usr/bin/env bash
# Prueba del núcleo de M4b (línea base, víctima, contadores, copia de permisos, liberación) sin ONOS
# ni Maven: solo javac. Lo llama instalar_r4.sh antes de compilar.
# Uso (desde la raíz del repositorio):  bash r4-ddos/onos-app-m4b/probar_m4b.sh
set -euo pipefail
D="$(cd "$(dirname "$0")" && pwd)/src"
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
javac -encoding UTF-8 -d "$OUT" $D/main/java/pe/edu/pucp/tel354/m4b/nucleo/*.java \
  $D/test/java/pe/edu/pucp/tel354/m4b/nucleo/NucleoPrueba.java 2>&1 | grep -v "^Picked up" || true
java -Dstdout.encoding=UTF-8 -cp "$OUT" pe.edu.pucp.tel354.m4b.nucleo.NucleoPrueba 2>&1 | grep -v "^Picked up"
exit "${PIPESTATUS[0]}"
