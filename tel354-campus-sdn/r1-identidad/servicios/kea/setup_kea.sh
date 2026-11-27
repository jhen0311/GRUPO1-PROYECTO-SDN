#!/usr/bin/env bash
# =====================================================================
# Kea DHCP4 y su Control Agent en S-SERVICIOS (10.200.0.13), con los
# leases en PostgreSQL (S-IDENTIDAD) y los relays de M1 (172.16.0.11-13).
# Lo mismo que el paso 8 de la guía del LAB5, para el piloto del LAB6.
# Uso (como root en S-SERVICIOS, desde la raíz del repositorio, después de red_servidor.sh):
#   bash r1-identidad/servicios/kea/setup_kea.sh [interfaz]      # por defecto ens4
# Kea arranca aunque PostgreSQL aún no responda, pero no entrega leases hasta que responda.
# =====================================================================
set -euo pipefail
cd "$(dirname "$0")"
source ../../../comun/config/${TEL354_ENV:-slice.env}
IF=${1:-ens4}
[ "$IF" = ens3 ] && { echo "ens3 es la interfaz de gestión: Kea no escucha ahí."; exit 1; }
python3 gen_kea_conf.py --iface "$IF" --ip "$IP_KEA" --db-host "$IP_PG" --db-pass "$KEA_DB_PW" \
  --relay "$IP_ONOS_1,$IP_ONOS_2,$IP_ONOS_3" --hooks "$KEA_HOOKS" > /etc/kea/kea-dhcp4.conf
cp kea-ctrl-agent.conf /etc/kea/kea-ctrl-agent.conf
# En Ubuntu 24.04 kea-ctrl-agent no arranca (ConditionFileNotEmpty) sin este archivo
echo -n "$KEA_DB_PW" > /etc/kea/kea-api-password
chown root:_kea /etc/kea/kea-api-password && chmod 640 /etc/kea/kea-api-password
kea-dhcp4 -t /etc/kea/kea-dhcp4.conf
systemctl enable kea-dhcp4-server kea-ctrl-agent >/dev/null 2>&1 || true
systemctl restart kea-dhcp4-server kea-ctrl-agent
sleep 2
systemctl is-active kea-dhcp4-server kea-ctrl-agent | paste -d' ' <(printf "kea-dhcp4\nkea-ctrl-agent\n") -
