#!/usr/bin/env bash
# =====================================================================
# R5 · Carga las firmas del borde en el IDS (VM IDS-Suricata).
# Suricata corre con un solo archivo de reglas (-S /etc/suricata/rules/tel354.rules, instalar_ids.sh):
# aquí se arma como reglas de R3 (local.rules) + reglas de R5 (r5.rules) y se reinicia Suricata.
# M4a ya traduce la categoría de trojan-activity («A Network Trojan was detected») a FIRMA_MALICIOSA.
#
# Uso (como root en IDS-Suricata, desde la raíz del repositorio; actualizar_listas.py lo llama solo):
#   bash r5-perimetral/ids/cargar_r5.sh
#   bash r5-perimetral/ids/cargar_r5.sh --quitar     # vuelve a solo las reglas de R3
# =====================================================================
set -euo pipefail
AQUI="$(cd "$(dirname "$0")" && pwd)"
RAIZ="$(cd "$AQUI/../.." && pwd)"
DEST=/etc/suricata/rules/tel354.rules
[ "$(id -u)" = 0 ] || { echo "Ejecutar como root (sudo -i)."; exit 1; }
[ -f "$RAIZ/r3-ataques-encubiertos/ids/local.rules" ] || { echo "Falta local.rules de R3"; exit 1; }
if [ "${1:-}" = "--quitar" ]; then
  install -m 644 "$RAIZ/r3-ataques-encubiertos/ids/local.rules" "$DEST"
else
  [ -f "$AQUI/r5.rules" ] || { echo "Falta r5.rules: correr actualizar_listas.py en SW-C1"; exit 1; }
  cat "$RAIZ/r3-ataques-encubiertos/ids/local.rules" "$AQUI/r5.rules" > "$DEST.nuevo"
  chmod 644 "$DEST.nuevo"
  mv "$DEST.nuevo" "$DEST"
fi
LOG=/var/log/suricata/suricata.log
ANTES=$(grep -ci "engine started" "$LOG" 2>/dev/null || true)
T0=$(date +%s%N)
systemctl restart suricata
for _ in $(seq 120); do                    # hasta 60 s: espera a que Suricata cargue las reglas
  [ "$(grep -ci "engine started" "$LOG" 2>/dev/null || true)" -gt "${ANTES:-0}" ] && break
  sleep 0.5
done
echo "Suricata: $(systemctl is-active suricata) · firmas: $(grep -c '^alert' "$DEST") (R5: $(grep -c '^alert.*TEL354 R5' "$DEST")) · listo en $(( ($(date +%s%N) - T0) / 1000000 )) ms"
grep -iE "error|failed" /var/log/suricata/suricata.log 2>/dev/null | tail -3 || true
