# shellcheck shell=bash
# =====================================================================
# v10.2 · reinstalar_app <app> <oar>: (re)instala y activa una app de ONOS en el clúster.
#
# En el clúster de tres instancias, la desinstalación tarda en propagarse: instalar a los pocos
# segundos de retirar la versión anterior hacía fallar el POST en silencio (visto en el slice con
# tel354.base, M1 y M2; cada instalador terminaba con un JSONDecodeError y había que instalar a mano).
# Aquí se espera a que ONOS confirme que la app ya no existe, se instala con hasta tres intentos
# mostrando la respuesta de ONOS si falla, y se espera a que la app aparezca antes de informar.
# Retirar una app hace que ONOS retire también las que dependen de ella (p. ej., M1 -> M2, M4a, M5).
# Requiere ONOS_URL y ONOS_AUTH (del perfil). Lo cargan instalar_m1.sh, instalar_m2.sh,
# instalar_m5.sh e instalar_r3.sh.
# =====================================================================
reinstalar_app() {
  local app="$1" oar="$2" resp cod est intento
  if curl -sf -u "$ONOS_AUTH" "$ONOS_URL/applications/$app" >/dev/null 2>&1; then
    curl -s -u "$ONOS_AUTH" -X DELETE "$ONOS_URL/applications/$app" >/dev/null 2>&1 || true
    echo "versión anterior de $app retirada (ONOS retira también las apps que dependen de ella)"
    for _ in $(seq 30); do
      curl -sf -u "$ONOS_AUTH" "$ONOS_URL/applications/$app" >/dev/null 2>&1 || break
      sleep 1
    done
    sleep 3
  fi
  for intento in 1 2 3; do
    resp=$(curl -s -w '\n%{http_code}' -u "$ONOS_AUTH" -X POST -H "Content-Type: application/octet-stream" \
           "$ONOS_URL/applications?activate=true" --data-binary @"$oar") || true
    cod=$(tail -1 <<<"$resp")
    if [ "$cod" = "200" ] || [ "$cod" = "201" ]; then echo "instalada y activa"; break; fi
    echo "intento $intento: ONOS respondió $cod: $(head -c 300 <<<"$resp" | head -1)"
    sleep 5
  done
  est=""
  for _ in $(seq 10); do
    est=$(curl -sf -u "$ONOS_AUTH" "$ONOS_URL/applications/$app" 2>/dev/null | python3 -c \
          'import json,sys; a=json.load(sys.stdin); print(a.get("state"), "| versión", a.get("version"))' 2>/dev/null) || true
    [ -n "$est" ] && break
    sleep 2
  done
  echo "Estado: ${est:-$app no aparece en ONOS (revisar: onos-cli 1 \"apps -s\")}"
}
