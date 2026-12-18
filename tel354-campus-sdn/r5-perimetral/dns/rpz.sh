#!/usr/bin/env bash
# =====================================================================
# R5 · Bloqueo de dominios maliciosos en el DNS del campus (BIND, S-SERVICIOS, 10.200.0.14).
# Usa una zona RPZ (Response Policy Zone): para cada dominio de listas/dominios_bloqueados.txt y
# sus subdominios, BIND responde NXDOMAIN en vez de resolverlo. Cada bloqueo queda en
# /var/log/named/rpz.log (quién preguntó, qué dominio y a qué hora).
# Rehace named.conf.options igual que scripts/servicios/setup_dns.sh, con «response-policy» agregado,
# y agrega la zona y el registro con un include en named.conf.local (no toca la zona del campus).
# Ajustes para el slice (sin IPv6 hacia afuera):
#   - BIND solo por IPv4 (-4): si no, pierde segundos probando servidores IPv6 inalcanzables;
#   - reenvía lo externo al DNS que ya usa la VM (DNS_EXTERNO, por defecto 8.8.8.8);
#   - qname-wait-recurse no: un dominio bloqueado da NXDOMAIN sin esperar a resolverlo.
#
# Uso (como root en S-SERVICIOS, desde la raíz del repositorio; actualizar_listas.py lo llama solo):
#   bash r5-perimetral/dns/rpz.sh            # aplica o actualiza la lista
#   bash r5-perimetral/dns/rpz.sh --quitar   # vuelve al DNS sin RPZ
# =====================================================================
set -euo pipefail
AQUI="$(cd "$(dirname "$0")" && pwd)"
RAIZ="$(cd "$AQUI/../.." && pwd)"
source "$RAIZ/comun/config/${TEL354_ENV:-slice.env}"
LISTA="$AQUI/../listas/dominios_bloqueados.txt"
INC=/etc/bind/named.conf.tel354-r5
ZONA=/etc/bind/db.rpz.tel354
DNS_EXTERNO="${DNS_EXTERNO:-8.8.8.8}"
[ "$(id -u)" = 0 ] || { echo "Ejecutar como root (sudo -i)."; exit 1; }

opciones() {   # opciones <con_rpz: 0|1>  (mismas opciones que setup_dns.sh)
  {
    echo "options {"
    echo "  directory \"/var/cache/bind\";"
    echo "  listen-on { ${IP_DNS}; 127.0.0.1; };"
    echo "  listen-on-v6 { none; };"
    echo "  allow-query { 10.0.0.0/8; 127.0.0.1; };"
    echo "  recursion yes;"
    if [ "$1" = 1 ]; then
      echo "  forwarders { ${DNS_EXTERNO}; };   // R5: lo externo, por el DNS de la VM (IPv4)"
      echo "  forward first;"
      echo "  response-policy { zone \"rpz.tel354\"; } qname-wait-recurse no;   // R5: dominios bloqueados"
    fi
    echo "};"
  } > /etc/bind/named.conf.options
}

solo_ipv4() {   # solo_ipv4 <1|0>: agrega o quita -4 en las opciones de arranque de named
  local f=/etc/default/named
  [ -f "$f" ] || return 0
  sed -i 's/ -4"/"/' "$f"
  [ "$1" = 1 ] && sed -i 's/^OPTIONS="\(.*\)"/OPTIONS="\1 -4"/' "$f"
  return 0
}

if [ "${1:-}" = "--quitar" ]; then
  opciones 0
  solo_ipv4 0
  sed -i "\|include \"$INC\";|d" /etc/bind/named.conf.local
  rm -f "$INC"
  named-checkconf && systemctl restart named
  echo "RPZ retirada: el DNS vuelve a resolver todo."
  exit 0
fi

[ -f "$LISTA" ] || { echo "Falta $LISTA"; exit 1; }
mkdir -p /var/log/named && chown bind:bind /var/log/named
SERIAL=$(date +%s)
{
  echo "\$TTL 60"
  echo "@ IN SOA localhost. ti.campus.pucp.edu.pe. ($SERIAL 300 60 600 60)"
  echo "@ IN NS localhost."
  N=0
  while read -r d; do
    d=$(echo "${d%%#*}" | tr -d '[:space:]' | tr 'A-Z' 'a-z'); d=${d%.}
    [ -n "$d" ] || continue
    echo "$d CNAME ."            # el dominio: NXDOMAIN
    echo "*.$d CNAME ."          # y todos sus subdominios
    N=$((N + 1))
  done < "$LISTA"
} > "$ZONA"
cat > "$INC" <<EOF
// R5 (r5-perimetral/dns/rpz.sh): zona de bloqueo y su registro. No editar a mano.
zone "rpz.tel354" { type master; file "$ZONA"; allow-query { none; }; };
logging {
  channel rpz_log { file "/var/log/named/rpz.log" versions 3 size 5m; print-time yes; severity info; };
  category rpz { rpz_log; };
};
EOF
grep -q "include \"$INC\";" /etc/bind/named.conf.local || echo "include \"$INC\";" >> /etc/bind/named.conf.local
opciones 1
solo_ipv4 1
named-checkzone rpz.tel354 "$ZONA" | tail -1
named-checkconf
systemctl restart named
sleep 1
echo "named: $(systemctl is-active named) · dominios bloqueados: $(grep -c ' CNAME \.$' "$ZONA" | awk '{print $1/2}')"
PRIMERO=$(grep -m1 ' CNAME \.$' "$ZONA" | awk '{print $1}')
[ -n "$PRIMERO" ] && echo "Prueba: $PRIMERO -> $(dig +noall +comments @"$IP_DNS" "$PRIMERO" | grep -o 'status: [A-Z]*') · paideia -> $(dig +short @"$IP_DNS" paideia.campus.pucp.edu.pe) · example.com -> $(dig +short +time=3 @"$IP_DNS" example.com | head -1)"
