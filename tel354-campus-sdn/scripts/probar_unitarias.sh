#!/usr/bin/env bash
# =====================================================================
# Pruebas unitarias automatizadas del núcleo de los módulos (plan del LAB7).
# No necesitan ONOS ni la topología: compilan el núcleo con javac (sin Maven)
# y ejecutan las pruebas de M2, M5, tel354.base y M6. Con --bd ejecuta además
# la prueba SQL de R1-03 (en S-IDENTIDAD, como root).
# Uso (raíz del repositorio):  bash scripts/probar_unitarias.sh [--bd]
# Sale con código 0 solo si todas pasan.
# =====================================================================
set -u
cd "$(dirname "$0")/.."
OUT=$(mktemp -d); FALLAS=0
export JAVA_TOOL_OPTIONS=
paso() { printf '\n== %s\n' "$1"; }
corre() { if "$@"; then echo "-> OK"; else echo "-> FALLA"; FALLAS=$((FALLAS+1)); fi; }

paso "1.5.1 · M1: relay DHCP con opción 82 (DhcpPrueba)"
M1=r1-identidad/onos-app-m1/src
corre bash -c "javac -d $OUT/m1 $M1/main/java/pe/edu/pucp/tel354/m1/nucleo/Dhcp.java $M1/test/java/pe/edu/pucp/tel354/m1/nucleo/DhcpPrueba.java && java -cp $OUT/m1 pe.edu.pucp.tel354.m1.nucleo.DhcpPrueba"

paso "2.1.1, 2.1.2 y 2.2.1 · M2: casos R2-01 a R2-03 (R2Prueba)"
STUBS=$(find comun/onos-app-base/banco/src/org/onlab -name '*.java' | tr '\n' ' ')
corre bash -c "javac -d $OUT/r2 $STUBS comun/tel354-api/src/main/java/pe/edu/pucp/tel354/api/Pipeline.java r2-autorizacion/onos-app-m2/src/main/java/pe/edu/pucp/tel354/m2/nucleo/*.java r2-autorizacion/onos-app-m2/src/test/java/pe/edu/pucp/tel354/m2/nucleo/R2Prueba.java && java -cp $OUT/r2 pe.edu.pucp.tel354.m2.nucleo.R2Prueba"

paso "2.2.2 · M2: matriz y Tabla 1 (Tabla1Prueba)"
M2=r2-autorizacion/onos-app-m2/src
corre bash -c "javac -d $OUT/m2 $M2/main/java/pe/edu/pucp/tel354/m2/nucleo/*.java $M2/test/java/pe/edu/pucp/tel354/m2/nucleo/Tabla1Prueba.java && java -cp $OUT/m2 pe.edu.pucp.tel354.m2.nucleo.Tabla1Prueba"

paso "5.1 · M5: evaluación (EvaluadorPrueba)"
A=comun/tel354-api/src/main/java/pe/edu/pucp/tel354/api/r3
M5=r3-ataques-encubiertos/onos-app-m5/src
corre bash -c "javac -d $OUT/m5 $A/Criticidad.java $A/Nivel.java $A/NivelAtaque.java $A/TipoAtaque.java $M5/main/java/pe/edu/pucp/tel354/m5/Criticidades.java $M5/main/java/pe/edu/pucp/tel354/m5/Evaluador.java $M5/test/java/pe/edu/pucp/tel354/m5/EvaluadorPrueba.java && java -cp $OUT/m5 pe.edu.pucp.tel354.m5.EvaluadorPrueba"

paso "7.1 · tel354.base: régimen de acceso y core (RegimenPrueba)"
B=comun/onos-app-base
corre bash -c "javac -d $OUT/base \$(find $B/banco/src/org/onlab -name '*.java') comun/tel354-api/src/main/java/pe/edu/pucp/tel354/api/Pipeline.java $B/src/main/java/pe/edu/pucp/tel354/base/nucleo/*.java $B/src/test/java/pe/edu/pucp/tel354/base/nucleo/RegimenPrueba.java && java -cp $OUT/base pe.edu.pucp.tel354.base.nucleo.RegimenPrueba"

paso "6.1 · M6: interpretación y registro (unittest)"
corre bash -c "cd r3-ataques-encubiertos/m6-auditoria && python3 -m unittest -q tests.test_m6"

paso "4.2.2 · IDS: normalización de alertas (unittest)"
corre bash -c "cd r3-ataques-encubiertos/ids && python3 -m unittest -q tests.test_ids_adapter"

if [ "${1:-}" = "--bd" ]; then
  paso "1.2 · R1-03: bloqueo por intentos fallidos (SQL)"
  corre bash -c "su postgres -c 'psql -q -d campus -v ON_ERROR_STOP=1' < comun/db/pruebas/prueba_bloqueo.sql"
fi

rm -rf "$OUT"
echo; [ $FALLAS -eq 0 ] && echo "Todas las pruebas unitarias pasaron" || echo "$FALLAS grupos con fallas"
exit $FALLAS
