#!/usr/bin/env bash
# =====================================================================
# Acción de wpa_cli (-a) en el host (P8 de M1 v1.1): cuando 802.1X se
# vuelve a completar sin que el usuario haga nada (M1 rebotó el puerto
# y envió un EAP-Request/Identity, p. ej. al pasar a Cuarentena), el
# host libera su IP y pide otra, como un cliente real al recuperar el
# enlace. Así Kea le entrega la IP del rol nuevo (10.‹112+N›.x.y).
# La instala login.sh; no se ejecuta a mano. Argumentos: interfaz evento
# =====================================================================
IF="$1"; EVENTO="$2"
AQUI="$(cd "$(dirname "$0")" && pwd)"
source "$AQUI/interfaz.sh"
[ "$IF" = "$IF_GESTION" ] && exit 1                    # ens3 no se toca
LOG=$RAIZ_SIS/run/tel354/wpa-accion-$IF.log
case "$EVENTO" in
CONNECTED)
  echo "$(date '+%F %T') 802.1X completado de nuevo: se renueva la IP" >> "$LOG"
  timeout 5 dhclient -r -lf "$RAIZ_SIS/run/dhclient-$IF.leases" -pf "$RAIZ_SIS/run/dhclient-$IF.pid" "$IF" >/dev/null 2>&1
  limpiar_ipv4 "$IF"
  timeout 30 dhclient -1 -lf "$RAIZ_SIS/run/dhclient-$IF.leases" -pf "$RAIZ_SIS/run/dhclient-$IF.pid" "$IF" >> "$LOG" 2>&1
  GW=$(awk '/option routers/ {gsub(";",""); g=$3} END {print g}' "$RAIZ_SIS/run/dhclient-$IF.leases" 2>/dev/null)
  # R5 (v10.5): los hosts no tienen ruta por defecto (la gestión no sale a Internet), así que la
  # salida a Internet es la del campus, por el gateway del rol. Con TEL354_INTERNET=0 no se agrega.
  if [ -n "$GW" ] && [ "${TEL354_INTERNET:-1}" = 1 ] && [ -z "$(ip -4 route show default)" ]; then
    ip route replace default via "$GW" dev "$IF"
  fi
  if [ -n "$GW" ] && ! ip -4 route show default | grep -q "dev $IF"; then
    ip route replace 10.0.0.0/8 via "$GW" dev "$IF"
  fi
  registrar_dns "$IF" "$RAIZ_SIS/run/dhclient-$IF.leases"   # v10.1 (C5)
  ip -br -4 addr show dev "$IF" >> "$LOG"
  ;;
DISCONNECTED)
  echo "$(date '+%F %T') 802.1X desconectado (puerto rebotado o sesión cerrada)" >> "$LOG"
  ;;
esac
