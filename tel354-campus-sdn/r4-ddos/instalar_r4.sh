#!/usr/bin/env bash
# =====================================================================
# R4 (v10.6.1): prueba el núcleo de M4b, lo compila, carga su network config
# y lo instala y activa en el clúster de ONOS 2.7.
# M4b solo requiere tel354.api: no depende de tel354.base, M1 ni M5 en
# onos.app.requires, así que reinstalarlos (p. ej., la fase 3 de R5) no lo retira.
# Uso (como root en VM-CLUSTER, desde la raíz del repositorio):
#   bash r4-ddos/instalar_r4.sh [--sin-compilar | --desinstalar]
# =====================================================================
set -euo pipefail
cd "$(dirname "$0")"
source ../comun/config/${TEL354_ENV:-slice.env}
source ../comun/lib/reinstalar_app.sh
APP=tel354.m4b
OAR=onos-app-m4b/target/tel354-m4b-2.0.0.oar

if [ "${1:-}" = "--desinstalar" ]; then
  curl -sf -u "$ONOS_AUTH" -X DELETE "$ONOS_URL/applications/$APP" >/dev/null && echo "M4b desinstalado (retira sus reglas 120/350 y sus meters)." \
    || echo "M4b no estaba instalado."
  exit 0
fi
if [ "${1:-}" != "--sin-compilar" ]; then
  echo "=== Prueba del núcleo de M4b (sin ONOS)"
  bash onos-app-m4b/probar_m4b.sh | tail -1
  echo "=== Compilando M4b"
  (cd onos-app-m4b && mvn -q clean install -DskipTests -Dcheckstyle.skip)
fi
[ -f "$OAR" ] || { echo "No existe $OAR"; exit 1; }

echo "=== Network config de R4 (tel354.m4b / r4)"
curl -sf -u "$ONOS_AUTH" -X POST -H "Content-Type: application/json" \
     "$ONOS_URL/network/configuration" -d @config/r4-netcfg.json && echo "cargada"

echo "=== Instalando y activando $APP"
reinstalar_app "$APP" "$OAR"
