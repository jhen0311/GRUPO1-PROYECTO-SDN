#!/usr/bin/env bash
# =====================================================================
# DNS del campus (BIND) en S-SERVICIOS: zona campus.pucp.edu.pe en IP_DNS
# (10.200.0.14), solo para la intranet. Lo mismo que el paso 8 de la guía
# del LAB5. ens3 no se toca: BIND escucha solo en IP_DNS y en 127.0.0.1.
# Uso (como root en S-SERVICIOS, desde la raíz del repositorio, después de red_servidor.sh):
#   bash scripts/servicios/setup_dns.sh
# =====================================================================
set -euo pipefail
source "$(cd "$(dirname "$0")/../.." && pwd)/comun/config/${TEL354_ENV:-slice.env}"
cat > /etc/bind/named.conf.options <<EOC
options {
  directory "/var/cache/bind";
  listen-on { ${IP_DNS}; 127.0.0.1; };
  listen-on-v6 { none; };
  allow-query { 10.0.0.0/8; 127.0.0.1; };
  recursion yes;
};
EOC
cat > /etc/bind/named.conf.local <<'EOC'
zone "campus.pucp.edu.pe" { type master; file "/etc/bind/db.campus"; };
EOC
cat > /etc/bind/db.campus <<EOC
\$TTL 300
@ IN SOA ns.campus.pucp.edu.pe. ti.campus.pucp.edu.pe. (1 300 60 600 300)
@ IN NS ns.campus.pucp.edu.pe.
ns         IN A ${IP_DNS}
paideia    IN A ${IP_CAMPUS_VIRTUAL}
biblioteca IN A ${IP_BIBLIOTECA}
labsdn     IN A ${IP_LAB_TEL354}
EOC
named-checkconf
systemctl enable named >/dev/null 2>&1 || true
systemctl restart named
sleep 1
echo "named: $(systemctl is-active named) · paideia -> $(dig +short @"$IP_DNS" paideia.campus.pucp.edu.pe)"
