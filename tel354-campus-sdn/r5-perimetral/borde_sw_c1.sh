#!/usr/bin/env bash
# =====================================================================
# R5 · Borde en SW-C1: salida de los usuarios a Internet (F10) con NAT.
#
#   Host ─ SW-A1/SW-C2 ─ SW-C1 (regla 190 de M8: MAC de wan0, puerto 4 + copia al IDS)
#        ─ wan0 (puerto interno de OVS) ─ Linux de SW-C1 (enruta y hace NAT) ─ ens3 ─ Internet
#
# Lo que hace:
#   1. Crea wan0, un puerto INTERNO de br0 con número OpenFlow 4 y MAC fija (02:00:00:00:00:fd).
#      No se agrega ninguna interfaz física al bridge: ens3 y ens4 siguen fuera de OVS, así que no
#      puede formarse un lazo ni una tormenta de broadcast. El Linux de SW-C1 ENRUTA (capa 3) entre
#      wan0 y ens3; un router no reenvía broadcasts.
#   2. Le da a wan0 la IP 10.255.255.1/30 y una ruta de vuelta 10.16.0.0/16 por un siguiente salto
#      fijo (10.255.255.2 con MAC 02:00:00:00:00:fe, ARP estático): el Linux nunca hace ARP hacia
#      los usuarios; el core entrega por la regla 200 de su pabellón y el acceso pone la MAC del host.
#   3. Agrega a nftables, con el comentario "tel354-r5" y sin tocar nada de la gestión:
#        - NAT (masquerade) de 10.16.0.0/16 al salir por la interfaz con Internet (ens3);
#        - permiso de reenvío wan0 -> ens3 solo para 10.16.0.0/16 y solo hacia IP públicas (nunca
#          hacia redes privadas del laboratorio); la vuelta ya la acepta "ct state established,related"
#          y lo que llega de Internet sin haberse pedido lo descarta la política drop que ya existe.
#
# Uso (como root en SW-C1, desde la raíz del repositorio):
#   bash r5-perimetral/borde_sw_c1.sh            # aplica (se puede repetir: es idempotente)
#   bash r5-perimetral/borde_sw_c1.sh --estado   # muestra wan0, rutas, reglas nft y contadores
#   bash r5-perimetral/borde_sw_c1.sh --borrar   # deja SW-C1 como antes de R5
#
# No es persistente: tras reiniciar la VM o recrear br0 (ovs_switch.sh SW-C1) hay que volver a correrlo.
# =====================================================================
set -euo pipefail
BR=br0
WAN=wan0
OFPORT=4
WAN_MAC=02:00:00:00:00:fd
WAN_IP=10.255.255.1/30
NH_IP=10.255.255.2
NH_MAC=02:00:00:00:00:fe
USUARIOS=10.16.0.0/16
MARCA=tel354-r5
PRIVADAS="{ 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16, 100.64.0.0/10, 169.254.0.0/16 }"

[ "$(id -u)" = 0 ] || { echo "Ejecutar como root (sudo -i)."; exit 1; }
ovs-vsctl br-exists "$BR" || { echo "No existe $BR: ¿es SW-C1?"; exit 1; }
EXT=$(ip -o route get 8.8.8.8 2>/dev/null | sed -n 's/.* dev \([^ ]*\).*/\1/p')
[ -n "$EXT" ] || { echo "SW-C1 no tiene ruta hacia Internet (ip route get 8.8.8.8)."; exit 1; }
[ "$EXT" != "$WAN" ] || { echo "La ruta a Internet sale por $WAN: revisar las rutas antes de seguir."; exit 1; }

# Borra las reglas nft con la marca (por handle), sin tocar las demás
borrar_nft() {
  local fam tabla cadena h
  for x in "inet filter forward" "ip nat postrouting"; do
    read -r fam tabla cadena <<<"$x"
    nft list chain "$fam" "$tabla" "$cadena" >/dev/null 2>&1 || continue
    for h in $(nft -a list chain "$fam" "$tabla" "$cadena" | sed -n "s/.*comment \"$MARCA\".*# handle \([0-9]*\)/\1/p"); do
      nft delete rule "$fam" "$tabla" "$cadena" handle "$h"
    done
  done
}

estado() {
  echo "=== $WAN en $BR"
  ovs-vsctl --columns=name,type,ofport,mac list interface "$WAN" 2>/dev/null || echo "sin $WAN"
  ip -br addr show dev "$WAN" 2>/dev/null || true
  echo "=== Rutas y vecino fijo"
  ip route show "$USUARIOS" || true
  ip neigh show "$NH_IP" dev "$WAN" 2>/dev/null || true
  echo "ip_forward = $(sysctl -n net.ipv4.ip_forward)"
  echo "=== Reglas nft de R5 (contadores)"
  nft -a list ruleset | grep "$MARCA" || echo "ninguna"
  echo "=== Reglas OpenFlow del borde en $BR (las instala M8)"
  ovs-ofctl -O OpenFlow13 dump-flows "$BR" | grep -E "priority=(190|195|220)[,]" \
    | sed -E 's/ *cookie=[^,]*,//; s/ *duration=[^,]*,//; s/ *idle_age=[^,]*,//' || echo "ninguna (¿falta la network config de M8?)"
}

case "${1:-}" in
  --estado) estado; exit 0 ;;
  --borrar)
    borrar_nft
    ip route del "$USUARIOS" via "$NH_IP" dev "$WAN" 2>/dev/null || true
    ovs-vsctl --if-exists del-port "$BR" "$WAN"
    echo "Borde de R5 retirado de SW-C1 (la gestión no cambió)."
    exit 0 ;;
  "") ;;
  *) echo "Uso: $0 [--estado|--borrar]"; exit 1 ;;
esac

echo "=== 1. Puerto interno $WAN (OpenFlow $OFPORT) en $BR"
ovs-vsctl --may-exist add-port "$BR" "$WAN" -- set interface "$WAN" type=internal \
  ofport_request="$OFPORT" mac="\"$WAN_MAC\""
for _ in $(seq 20); do ip link show "$WAN" >/dev/null 2>&1 && break; sleep 0.2; done
OF=$(ovs-vsctl get interface "$WAN" ofport)
[ "$OF" = "$OFPORT" ] || { echo "$WAN quedó con el puerto OpenFlow $OF y no $OFPORT: ¿el 4 está ocupado?"; exit 1; }
sysctl -qw "net.ipv6.conf.$WAN.disable_ipv6=1" || true
ip link set "$WAN" address "$WAN_MAC"
ip link set "$WAN" up
ip addr replace "$WAN_IP" dev "$WAN"

echo "=== 2. Vuelta hacia los usuarios ($USUARIOS) por un siguiente salto fijo"
ip neigh replace "$NH_IP" lladdr "$NH_MAC" dev "$WAN" nud permanent
ip route replace "$USUARIOS" via "$NH_IP" dev "$WAN"
sysctl -qw net.ipv4.ip_forward=1

echo "=== 3. nftables: NAT y reenvío de $USUARIOS por $EXT (marca $MARCA)"
borrar_nft
nft insert rule inet filter forward iifname "$WAN" oifname "$EXT" ip saddr "$USUARIOS" ip daddr != "$PRIVADAS" counter accept comment "\"$MARCA\""
nft add rule ip nat postrouting oifname "$EXT" ip saddr "$USUARIOS" counter masquerade comment "\"$MARCA\""

echo
estado
echo
echo "Listo. Falta que M8 instale la 190 hacia el puerto $OFPORT (network config con \"salida\": 4)."
