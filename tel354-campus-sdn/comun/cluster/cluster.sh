#!/usr/bin/env bash
# =====================================================================
# Clúster de control del piloto en la VM Controlador (LAB6, Tabla 2):
# 3 nodos Atomix 3.1 y 3 instancias de ONOS 2.7 en contenedores Docker.
#
#   red interna 192.168.200.0/24  Atomix <-> ONOS (no sale al slice)
#   in-band (macvlan)             onos-1 172.16.0.11 y onos-2 172.16.0.12 por IF_SWC1 (SW-C1)
#                                 onos-3 172.16.0.13 por IF_SWC2 (SW-C2)
#
# Uso (como root en el Controlador, desde la raíz del repositorio):
#   bash comun/cluster/cluster.sh crear      # genera la configuración y levanta los 6 contenedores
#   bash comun/cluster/cluster.sh recrear onos-2  # v10.4 (C5): recrea una instancia con --init y heap fijo;
#                                            # las otras dos siguen y le reenvían las apps al volver
#   bash comun/cluster/cluster.sh inband     # (re)conecta onos-1..3 a la red in-band (tras reiniciarlos)
#   bash comun/cluster/cluster.sh inband onos-1   # solo esa instancia (tras docker start onos-1)
#   bash comun/cluster/cluster.sh estado     # contenedores, nodos del clúster y switches
#   bash comun/cluster/cluster.sh maestria   # regiones por pabellón y core, balanceo por regiones y mlb
#   bash comun/cluster/cluster.sh vigia      # instala el servicio tel354-vigia: in-band y maestría
#                                            # automáticos cada vez que arranca una instancia
#   bash comun/cluster/cluster.sh borrar     # elimina contenedores y red interna
# IF_SWC1 e IF_SWC2 vienen de slice.env (ens4 y ens5); ens3 (gestión) no se toca.
# =====================================================================
set -euo pipefail
RAIZ="$(cd "$(dirname "$0")/../.." && pwd)"
source "$RAIZ/comun/config/slice.env"
IF_SWC1=${IF_SWC1:-ens4}
IF_SWC2=${IF_SWC2:-ens5}
for i in "$IF_SWC1" "$IF_SWC2"; do
  [ "$i" = ens3 ] && { echo "ens3 es la interfaz de gestión: no se usa para el plano de control."; exit 1; }
done
GEN="$RAIZ/comun/cluster/generado"
RED=onos-int

pid() { docker inspect -f '{{.State.Pid}}' "$1"; }

# v10.4 (C5): --init deja un init (tini) como PID 1, que reenvía el SIGTERM a ONOS: un docker stop o
# restart cierra ONOS en orden en vez de matarlo a los 10 s. ONOS_JAVA_OPTS fija el heap de cada instancia.
onos_run() {   # onos_run <N>
  local i=$1 ip_o
  eval ip_o=\$DOCKER_ONOS_$i
  docker rm -f onos-$i >/dev/null 2>&1 || true
  docker run -d --init --name onos-$i --hostname onos-$i --net $RED --ip "$ip_o" --restart unless-stopped \
    -e ONOS_APPS="drivers,openflow,gui2" \
    -e JAVA_OPTS="${ONOS_JAVA_OPTS:-}" \
    -v "$GEN/onos-$i.json:/root/onos/config/cluster.json:ro" \
    -v /etc/tel354/certs:/etc/tel354/certs:ro \
    "$IMG_ONOS" >/dev/null
  echo "  onos-$i en $ip_o (--init, JAVA_OPTS=${ONOS_JAVA_OPTS:-por defecto})"
}

# Interfaz macvlan dentro del contenedor (namespace de red del proceso), con IP y MAC fijas,
# ruta a los servidores (10.200.0.0/16) por el gateway virtual y su ARP estático.
inband_nodo() {   # inband_nodo <contenedor> <interfaz padre> <ip> <mac>
  local c=$1 padre=$2 ip=$3 mac=$4 p
  p=$(pid "$c")
  ip link del "mv-$c" 2>/dev/null || true
  nsenter -t "$p" -n ip link del inband 2>/dev/null || true
  ip link add "mv-$c" link "$padre" address "$mac" type macvlan mode bridge
  ip link set "mv-$c" netns "$p"
  nsenter -t "$p" -n ip link set "mv-$c" name inband
  nsenter -t "$p" -n ip addr add "$ip/16" dev inband
  nsenter -t "$p" -n ip link set inband up
  nsenter -t "$p" -n ip route replace 10.200.0.0/16 via 172.16.0.1 dev inband
  nsenter -t "$p" -n ip neigh replace 172.16.0.1 lladdr "$MAC_GW" dev inband nud permanent
  echo "  $c: inband $ip ($mac) sobre $padre"
}

inband() {   # inband [onos-N]: sin argumento, el host y las tres instancias
  case "${1:-}" in
    onos-1) inband_nodo onos-1 "$IF_SWC1" "$IP_ONOS_1" "$MAC_ONOS_1"; return ;;
    onos-2) inband_nodo onos-2 "$IF_SWC1" "$IP_ONOS_2" "$MAC_ONOS_2"; return ;;
    onos-3) inband_nodo onos-3 "$IF_SWC2" "$IP_ONOS_3" "$MAC_ONOS_3"; return ;;
  esac
  ip link set "$IF_SWC1" up; ip link set "$IF_SWC2" up
  # El host Docker también usa la red in-band (172.16.0.10) para base_slice.py y psql
  ip addr replace "$IP_CLUSTER_HOST/16" dev "$IF_SWC1"
  ip route replace 10.200.0.0/16 via 172.16.0.1 dev "$IF_SWC1"
  ip neigh replace 172.16.0.1 lladdr "$MAC_GW" dev "$IF_SWC1" nud permanent
  inband_nodo onos-1 "$IF_SWC1" "$IP_ONOS_1" "$MAC_ONOS_1"
  inband_nodo onos-2 "$IF_SWC1" "$IP_ONOS_2" "$MAC_ONOS_2"
  inband_nodo onos-3 "$IF_SWC2" "$IP_ONOS_3" "$MAC_ONOS_3"
}

case "${1:-}" in
crear)
  python3 "$RAIZ/comun/cluster/gen_cluster.py" "$GEN"
  docker network inspect $RED >/dev/null 2>&1 || docker network create --subnet "$RED_DOCKER" $RED
  for i in 1 2 3; do
    eval ip_a=\$DOCKER_ATOMIX_$i
    docker rm -f atomix-$i >/dev/null 2>&1 || true
    docker run -d --name atomix-$i --hostname atomix-$i --net $RED --ip "$ip_a" --restart unless-stopped \
      -v "$GEN/atomix-$i.json:/opt/atomix/conf/atomix.json:ro" \
      "$IMG_ATOMIX" --config /opt/atomix/conf/atomix.json --ignore-resources >/dev/null
    echo "  atomix-$i en $ip_a"
  done
  sleep 10
  for i in 1 2 3; do
    eval ip_o=\$DOCKER_ONOS_$i
    onos_run "$i"
  done
  sleep 5
  inband
  install -m 755 "$RAIZ/comun/cluster/onos-cli" "$RAIZ/comun/cluster/onos-logs" /usr/local/bin/
  echo "Clúster creado. ONOS tarda 1-2 min en arrancar: bash comun/cluster/cluster.sh estado"
  echo "Con el clúster READY: bash comun/cluster/cluster.sh vigia (in-band y maestría automáticos)"
  ;;
inband)
  inband "${2:-}"
  ;;
recrear)
  # De a una instancia y con las otras dos READY: el contenedor nuevo vuelve a unirse al clúster y
  # recibe las apps instaladas de las otras dos. El vigía repone el in-band y la maestría al arrancar.
  c=${2:?Uso: cluster.sh recrear onos-1|onos-2|onos-3}
  [[ "$c" =~ ^onos-[123]$ ]] || { echo "Instancia no válida: $c"; exit 1; }
  [ -f "$GEN/${c}.json" ] || { echo "Falta $GEN/${c}.json: correr antes cluster.sh crear"; exit 1; }
  onos_run "${c#onos-}"
  echo "Esperar READY (onos-cli 1 nodes); el vigía repone el in-band. Verificar: docker inspect -f '{{.HostConfig.Init}}' $c"
  ;;
maestria)
  python3 "$RAIZ/comun/cluster/maestria.py" "${@:2}"
  ;;
vigia)
  # Servicio que restablece el in-band y la maestría cada vez que arranca una instancia (v10.3)
  cat > /etc/systemd/system/tel354-vigia.service <<EOF
[Unit]
Description=TEL354 vigía del clúster ONOS (in-band y maestría por región)
After=docker.service
Requires=docker.service

[Service]
ExecStart=/bin/bash $RAIZ/comun/cluster/vigia.sh
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
EOF
  systemctl daemon-reload
  systemctl enable --now tel354-vigia
  sleep 2; systemctl --no-pager --lines=5 status tel354-vigia | sed -n '1,12p'
  ;;
estado)
  docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Image}}' | grep -E 'NAMES|onos|atomix'
  echo "--- nodos y switches (REST de onos-1)"
  curl -s -u "$ONOS_AUTH" "$ONOS_URL/cluster" | python3 -c \
    'import json,sys; [print("  ", n["id"], n["ip"], n["status"]) for n in json.load(sys.stdin)["nodes"]]' || true
  curl -s -u "$ONOS_AUTH" "$ONOS_URL/devices" | python3 -c \
    'import json,sys; [print("  ", d["id"], "disponible" if d["available"] else "NO disponible", d.get("annotations",{}).get("managementAddress","")) for d in json.load(sys.stdin)["devices"]]' || true
  curl -s -u "$ONOS_AUTH" "$ONOS_URL/mastership/of:0000000000000001/master" 2>/dev/null | sed 's/^/   master SW-A1: /'; echo
  ;;
borrar)
  for c in onos-1 onos-2 onos-3 atomix-1 atomix-2 atomix-3; do docker rm -f $c >/dev/null 2>&1 || true; done
  docker network rm $RED >/dev/null 2>&1 || true
  echo "Clúster eliminado."
  ;;
*)
  sed -n '2,21p' "$0"; exit 1 ;;
esac
