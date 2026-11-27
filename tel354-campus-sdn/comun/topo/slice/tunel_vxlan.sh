#!/usr/bin/env bash
# =====================================================================
# Túneles VXLAN host <-> switch de acceso del piloto (LAB6), mientras la red
# del slice no reenvíe EAPOL (01:80:c2:00:00:03) por los enlaces E13 a E16.
# Con la opción A (EAPOL habilitado) no se usan: el login va directo por ens4.
#
#   par  host       switch  NIC del switch  puerto OF  IP switch / host     VNI   interfaz del host
#    1   Ubuntu-1   SW-A1   ens5 (E13)      2          172.31.21.2 / .1     1001  vx-swa1
#    2   Kali-1     SW-A1   ens6 (E14)      3          172.31.22.2 / .1     1002  vx-swa1
#    3   Ubuntu-2   SW-A2   ens5 (E15)      2          172.31.23.2 / .1     1003  vx-swa2
#    4   Kali-2     SW-A2   ens6 (E16)      3          172.31.24.2 / .1     1004  vx-swa2
# (NIC y puerto salen de comun/config/topologia_slice.json)
#
# No es persistente: se vuelve a ejecutar tras reiniciar la VM o si systemd-networkd reaplica
# netplan. ens3 (gestión) no se toca.
#
# Uso (como root, desde la raíz del repositorio):
#   bash comun/topo/slice/tunel_vxlan.sh SW-A1               # en el switch (sus dos pares)
#   bash comun/topo/slice/tunel_vxlan.sh host 1 [ens4]       # en el host del par 1 (Ubuntu-1)
#   bash comun/topo/slice/tunel_vxlan.sh SW-A1 --borrar      # opción A: puertos ens5/ens6 al bridge
#   bash comun/topo/slice/tunel_vxlan.sh host 1 --borrar
# =====================================================================
set -euo pipefail
RAIZ="$(cd "$(dirname "$0")/../../.." && pwd)"
QUE=${1:?Uso: tunel_vxlan.sh SW-A1|SW-A2 [--borrar]  o  tunel_vxlan.sh host <1-4> [interfaz] [--borrar]}
BORRAR=""; for a in "$@"; do [ "$a" = "--borrar" ] && BORRAR=1; done

# Pares del switch: "par nic puerto"
pares() {
  python3 - "$RAIZ/comun/config/topologia_slice.json" "$1" <<'PY'
import json, sys
t = json.load(open(sys.argv[1]))["switches"][sys.argv[2]]
base = 1 if t["pabellon"] == 1 else 3
hosts = sorted((int(p), d["nic"]) for p, d in t["puertos"].items() if not d["hacia"].startswith("SW-"))
for i, (puerto, nic) in enumerate(hosts):
    print(base + i, nic, puerto)
PY
}

if [ "$QUE" = SW-A1 ] || [ "$QUE" = SW-A2 ]; then
  BR=br0
  while read -r N NIC PUERTO; do
    [ "$NIC" = ens3 ] && { echo "ens3 es la interfaz de gestión."; exit 1; }
    if [ -n "$BORRAR" ]; then
      ovs-vsctl --if-exists del-port $BR "vx-h$N"
      ip addr flush dev "$NIC"
      ovs-vsctl --may-exist add-port $BR "$NIC" -- set interface "$NIC" ofport_request="$PUERTO"
      echo "par $N: $NIC de vuelta en $BR (puerto $PUERTO), sin túnel"
    else
      ovs-vsctl --if-exists del-port $BR "$NIC"
      ip link set "$NIC" up
      ip addr replace "172.31.2$N.2/30" dev "$NIC"
      ovs-vsctl --may-exist add-port $BR "vx-h$N" -- set interface "vx-h$N" type=vxlan \
        options:remote_ip="172.31.2$N.1" options:local_ip="172.31.2$N.2" options:key="100$N" ofport_request="$PUERTO"
      echo "par $N: $NIC 172.31.2$N.2/30, vx-h$N (VNI 100$N) en el puerto $PUERTO"
    fi
  done < <(pares "$QUE")
  ovs-vsctl list-ports $BR | xargs echo "puertos de $BR:"
  ovs-ofctl -O OpenFlow13 show $BR | grep -E '^ [0-9]+\(' || true
elif [ "$QUE" = host ]; then
  N=${2:?Falta el número de par (1 a 4)}
  [[ "$N" =~ ^[1-4]$ ]] || { echo "Par $N no válido (1 a 4)."; exit 1; }
  IF=${3:-ens4}; [ "$IF" = "--borrar" ] && IF=ens4
  G=$(head -1 /etc/tel354/if_gestion 2>/dev/null | tr -d '[:space:]'); G=${G:-ens3}
  [ "$IF" = "$G" ] && { echo "$IF es la interfaz de gestión y no se toca."; exit 1; }
  VX=vx-swa$(( (N + 1) / 2 ))
  ip link del "$VX" 2>/dev/null || true
  ip addr flush dev "$IF" scope global
  ip link set "$IF" up
  if [ -n "$BORRAR" ]; then
    echo "$VX borrado; $IF sin IPv4 hasta el login (opción A)"
    exit 0
  fi
  ip addr add "172.31.2$N.1/30" dev "$IF"
  ip link add "$VX" type vxlan id "100$N" remote "172.31.2$N.2" local "172.31.2$N.1" dev "$IF" dstport 4789
  ip link set "$VX" up
  sleep 2
  ping -c 3 -W 1 "172.31.2$N.2" >/dev/null && echo "$VX listo: $IF 172.31.2$N.1/30 responde el switch" \
    || echo "Sin respuesta de 172.31.2$N.2: montar primero el lado del switch (tunel_vxlan.sh SW-A$(( (N + 1) / 2 )))"
else
  sed -n '2,24p' "$0"; exit 1
fi
