#!/usr/bin/env bash
# =====================================================================
# Vigía del clúster (v10.3). Lo ejecuta el servicio tel354-vigia (systemd) en VM-CLUSTER.
#
# Cuando un contenedor onos-N arranca (docker start, reinicio por la política --restart o
# reinicio de la VM), su red in-band se pierde: está en el namespace del proceso anterior.
# El vigía la restablece sola (cluster.sh inband onos-N) y, cuando la instancia queda READY,
# reaplica la maestría por región (maestria.py), que es idempotente.
#
# Tras una caída abrupta, el kernel puede tardar cerca de 2 min en destruir el namespace
# anterior y su macvlan con la misma MAC; mientras tanto, subir la nueva falla con
# "Address already in use" y la interfaz queda DOWN. Por eso el in-band se reintenta cada
# 5 s hasta 5 min y solo se da por bueno si la interfaz está UP y con su ruta. READY se
# consulta en la REST de la propia instancia: las demás pueden seguir viéndola READY unos
# segundos después de caer.
# =====================================================================
set -u
RAIZ="$(cd "$(dirname "$0")/../.." && pwd)"
source "$RAIZ/comun/config/slice.env"

log() { echo "vigía: $*"; }

lista() {   # lista <onos-N>: la REST de la propia instancia responde y la declara READY
  local ip
  eval ip=\$DOCKER_ONOS_${1#onos-}
  curl -s -m 3 -u "$ONOS_AUTH" "http://$ip:8181/onos/v1/cluster" 2>/dev/null | python3 -c '
import json, sys
try:
    d = json.load(sys.stdin)
except ValueError:
    sys.exit(1)
sys.exit(0 if any(n["id"] == sys.argv[1] and n.get("status") == "READY" for n in d.get("nodes", [])) else 1)
' "$1"
}

tiene_inband() {   # la interfaz existe, está UP y tiene la ruta a los servidores (último paso)
  local p
  p=$(docker inspect -f '{{.State.Pid}}' "$1" 2>/dev/null) || return 1
  [ "$p" -gt 0 ] || return 1
  nsenter -t "$p" -n ip -o link show dev inband up 2>/dev/null | grep -q inband &&
    nsenter -t "$p" -n ip route show 10.200.0.0/16 dev inband 2>/dev/null | grep -q .
}

atender() {   # atender <onos-N>
  local c=$1 i
  log "$c arrancó: restableciendo in-band"
  for i in $(seq 60); do
    sleep 5
    if bash "$RAIZ/comun/cluster/cluster.sh" inband "$c" 2>&1 && tiene_inband "$c"; then break; fi
    log "$c: el kernel aún no libera la interfaz anterior; reintento en 5 s ($i/60)"
  done
  if ! tiene_inband "$c"; then
    log "$c: sin in-band tras 5 min; ejecutar: bash comun/cluster/cluster.sh inband $c"
    return
  fi
  for i in $(seq 60); do lista "$c" && break; sleep 5; done
  if lista "$c"; then
    log "$c READY: reaplicando la maestría por región"
    python3 "$RAIZ/comun/cluster/maestria.py"
  else
    log "$c no llegó a READY en 5 min; la maestría se reaplicará en su próximo arranque"
  fi
}

# Pasada inicial
for c in onos-1 onos-2 onos-3; do
  [ "$(docker inspect -f '{{.State.Running}}' "$c" 2>/dev/null)" = true ] || continue
  tiene_inband "$c" || atender "$c" &
done
( for i in $(seq 60); do lista onos-1 || lista onos-2 || lista onos-3 && break; sleep 5; done
  python3 "$RAIZ/comun/cluster/maestria.py" ) &

# Arranques posteriores
log "escuchando arranques de onos-1..3"
docker events --filter type=container --filter event=start --format '{{.Actor.Attributes.name}}' |
while read -r c; do
  case "$c" in
    onos-1|onos-2|onos-3) atender "$c" & ;;
  esac
done
