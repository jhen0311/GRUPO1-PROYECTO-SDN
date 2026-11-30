#!/usr/bin/env bash
# =====================================================================
# Compila M1, carga su network config (generada del perfil TEL354_ENV)
# y lo instala y activa en ONOS 2.7 (en el clúster, en las 3 instancias).
# Requisitos: Java 11, Maven 3.6+, tel354-api instalado (comun/tel354-api/instalar_api.sh).
# Uso (como root en el Controlador, desde la raíz del repositorio):
#   bash r1-identidad/onos-app-m1/instalar_m1.sh            # compilar + instalar
#   bash r1-identidad/onos-app-m1/instalar_m1.sh --sin-compilar
#   bash r1-identidad/onos-app-m1/instalar_m1.sh --desinstalar
# =====================================================================
set -euo pipefail
cd "$(dirname "$0")"
source ../../comun/config/${TEL354_ENV:-slice.env}   # piloto: slice.env; una instancia: TEL354_ENV=una_instancia.env
APP=tel354.m1
OAR=target/tel354-m1-2.0.0.oar

if [ "${1:-}" = "--desinstalar" ]; then
  curl -sf -u "$ONOS_AUTH" -X DELETE "$ONOS_URL/applications/$APP" >/dev/null && echo "M1 desinstalado." \
    || echo "M1 no estaba instalado."
  exit 0
fi

if [ "${1:-}" != "--sin-compilar" ]; then
  echo "=== Compilando M1"
  mvn -q clean install -DskipTests
fi
[ -f "$OAR" ] || { echo "No existe $OAR"; exit 1; }

echo "=== Network config de M1"
NETCFG=${M1_NETCFG:-/tmp/m1-netcfg.json}
[ -n "${M1_NETCFG:-}" ] || python3 gen_m1_netcfg.py > "$NETCFG"
curl -sf -u "$ONOS_AUTH" -X POST -H "Content-Type: application/json" \
     "$ONOS_URL/network/configuration" -d @"$NETCFG" && echo "cargada ($NETCFG)"

echo "=== Instalando y activando $APP"
source ../../comun/lib/reinstalar_app.sh      # v10.2: espera la desinstalación y reintenta
reinstalar_app "$APP" "$OAR"
echo "Reinstalar M1 retira M2, M4a y M5 (dependen de M1): bash r3-ataques-encubiertos/instalar_r3.sh --sin-compilar m2 m4a m5"
echo "En la consola de cada instancia:  apps -s -a | grep tel354   y   log:tail | grep M1"
