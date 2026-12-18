# Guía R5 · Borde de SW-C1: salida a Internet, bloqueo y detección (v10.5)

**Fecha:** 16/12/2026 · **Código:** `tel354-campus-sdn-v10.5.zip` (rama `r5-borde`, sobre la v10.4 entregada)

## 0. Qué se logra

R5 pide dos cosas: **detectar y analizar tráfico malicioso con un IDS** y **bloquear el tráfico desde y hacia IP o URL maliciosas o zombis**. Esta guía solo agrega lo que cubre esas dos cosas y lo estrictamente necesario para que funcionen (la salida a Internet). Esta guía despliega el borde que el informe dejó como diseño (F10) sin crear VMs, enlaces ni namespaces, y sin tocar la configuración de `ens3`.

```
Host ── SW-A1 ── SW-C1 ── regla 190 (M8): MAC de wan0, puerto 4 + copia al IDS (puerto 5)
                   │
                 wan0  (puerto INTERNO de br0, OpenFlow 4)
                   │
           Linux de SW-C1: enruta + NAT (nftables)  ──  ens3 ── Internet
```

- `wan0` no es una interfaz física: es un puerto interno de OVS que entrega el paquete al Linux de SW-C1. `ens3` y `ens4` siguen **fuera** de br0, así que no puede formarse un lazo ni una tormenta de broadcast. Linux enruta en capa 3 y un router no reenvía broadcasts.
- La vuelta: el NAT traduce la respuesta, Linux la manda por `wan0` hacia un siguiente salto fijo (ARP estático) y el core la entrega con sus reglas 200 de siempre. El switch de acceso pone la MAC del host.

| Criterio de R5 | Pieza | Dónde |
|---|---|---|
| Salida a Internet solo con sesión | 190 de M8 + NAT + ruta por defecto del host al hacer login | SW-C1, `login.sh` |
| Bloquear IP maliciosas (los dos sentidos) | Reglas 195 (salida) y 220 (entrada) de M8: el paquete va **solo** al IDS | SW-C1 |
| Bloquear URL / dominios | Zona RPZ en BIND: NXDOMAIN | S-SERVICIOS |
| Detectar y analizar (IDS) | `r5.rules`: salida a IP de la lista (sid 1005001 → M4a → M5 contiene al host zombi), entrada desde ellas (1005002) y HTTP/TLS hacia dominios bloqueados (1005200 y 1005300) | IDS-Suricata |
| Listas actualizables | `actualizar_listas.py`: locales + Feodo Tracker (abuse.ch), tope 256 | SW-C1 → VM-CLUSTER, IDS, S-SERVICIOS |

*Tabla 1. Qué cubre cada pieza*

**¿IDS, IPS o ambos?** (pregunta del enunciado). Ambos, repartidos: Suricata queda como IDS pasivo sobre la copia del tráfico, así que una falla del IDS no corta la red. El bloqueo lo hace la red: M8 en el borde (lista de IP), el DNS (dominios) y M5 en el switch de acceso del host cuando el IDS detecta algo. **¿Cómo detectar una IP o URL maliciosa?** Por reputación: listas públicas actualizables (Feodo Tracker de abuse.ch, servidores de mando de botnets) más una lista local, y firmas del IDS sobre el nombre del sitio (HTTP Host y TLS SNI).

**Lo que no se agrega:** nada entra desde Internet sin haberse pedido porque el NAT solo deja volver las respuestas y la cadena `forward` de SW-C1 ya descarta el resto; no hacen falta reglas extra para eso.

**Antes de empezar**
- Reinstalar `tel354.base` retira M1, M2, M3, M4a y M5 (dependen de ella), así que **se cierran todas las sesiones**. Hacerlo cuando nadie esté probando.
- Calcular ~45 min para el despliegue (fases 1 a 6) y ~45 min para las pruebas.
- Mantener **dos** sesiones SSH abiertas a SW-C1 mientras se trabaja en ella.
- El código ya pasó aquí la prueba del conjunto de reglas y el banco de la app (`banco.sh`, 56 de 56 verificaciones, con un escenario nuevo para el borde) y la validación de las firmas con Suricata 7 (`suricata -T` y una captura de prueba: alerta 1005001 hacia 1.0.0.1, ninguna hacia 1.1.1.1). La compilación con Maven contra ONOS 2.7.0 la hace `instalar_base.sh` en VM-CLUSTER.

---

## 1. Copiar la v10.5 a las VMs

En la terminal de tu PC (PowerShell, con la VPN activa), desde la carpeta del zip, ejecutar:

```powershell
scp tel354-campus-sdn-v10.5.zip ubuntu@10.20.11.50:
```

En `root@sw-c1:~#` (después de `sudo -i`), ejecutar. Instala la v10.5 en SW-C1 y la copia a las VMs que la usan. La versión anterior queda en `tel354-campus-sdn.anterior` en cada una:

```bash
ZIP=/home/ubuntu/tel354-campus-sdn-v10.5.zip
instalar() { rm -rf tel354-campus-sdn.anterior; [ -d tel354-campus-sdn ] && mv tel354-campus-sdn tel354-campus-sdn.anterior; python3 -m zipfile -e "$1" /root/; }
cd /root && instalar "$ZIP" && echo "sw-c1 listo"
for vm in vm-cluster ids-suricata s-servicios ubuntu-1 kali-1 ubuntu-2 kali-2; do
  scp -q "$ZIP" root@$vm:/root/ && ssh root@$vm "cd /root && rm -rf tel354-campus-sdn.anterior && \
    mv tel354-campus-sdn tel354-campus-sdn.anterior && python3 -m zipfile -e /root/$(basename $ZIP) /root/ && echo $vm listo"
done
```

Resultado esperado: `sw-c1 listo` y una línea `listo` por VM. SW-A1, SW-A2 y SW-C2 no cambian.

> Si alguna VM tenía cambios locales en el repositorio (por ejemplo, una MAC corregida a mano), están en `tel354-campus-sdn.anterior`: compararlos con `diff -r` antes de seguir.

---

## 2. SW-C1: puerto `wan0` y NAT

En `root@sw-c1:~/tel354-campus-sdn#` ejecutar:

```bash
ovs-ofctl -O OpenFlow13 show br0 | grep -E '^ [0-9]+\('     # el puerto 4 debe estar libre
bash r5-perimetral/borde_sw_c1.sh
```

Resultado esperado:
- `wan0` con `type: internal`, `ofport: 4` y MAC `02:00:00:00:00:fd`, e IP `10.255.255.1/30`.
- `10.16.0.0/16 via 10.255.255.2 dev wan0` y el vecino `10.255.255.2` con `PERMANENT`.
- `ip_forward = 1`.
- Dos reglas nft con `tel354-r5`: el `accept` de `wan0 → ens3` (solo hacia IP públicas, para que SW-C1 no sirva de puente hacia redes privadas del laboratorio) y el `masquerade`.
- `Reglas OpenFlow del borde: ninguna`. Es normal: la 190 la instala M8 en la fase 3.

Las reglas de gestión (DNAT 2202 a 2244 y el masquerade de 192.168.100.0/24) **no cambian**: compararlas con `nft list ruleset | grep -v tel354`.

**Captura R5-G01:** la salida de `borde_sw_c1.sh`.

---

## 3. VM-CLUSTER: M8 con el borde

Primero se guarda el `.oar` que está funcionando, por si hay que volver. Luego se compila e instala la nueva `tel354.base` y se reinstalan las apps que dependen de ella.

En `root@vm-cluster:~/tel354-campus-sdn#` ejecutar:

```bash
cp ../tel354-campus-sdn.anterior/comun/onos-app-base/target/tel354-base-2.0.0.oar /root/tel354-base-v10.4.oar 2>/dev/null; ls -la /root/tel354-base-v10.4.oar
python3 comun/onos-app-base/gen_base_netcfg.py > /tmp/base-netcfg.json && python3 -c "import json; c=json.load(open('/tmp/base-netcfg.json'))['apps']['tel354.base']['base']['cores'][0]; print(c['id'], c['defecto'], c.get('bloqueo'))"
```

Resultado esperado: `of:00000000000000c1 {'puerto': 4, 'espejo': 5, 'mac': '02:00:00:00:00:fd'} ['1.0.0.1/32']`.

```bash
bash comun/onos-app-base/instalar_base.sh
bash r1-identidad/onos-app-m1/instalar_m1.sh
bash r2-autorizacion/onos-app-m2/instalar_m2.sh
bash r3-ataques-encubiertos/instalar_r3.sh m3 m4a m5
onos-cli 1 "apps -s -a" | grep tel354
onos-cli 1 tel354:base
```

Resultado esperado:
- `instalar_base.sh`: `Resultado: todas las verificaciones pasan` dos veces (conjunto de reglas y banco) e `instalada y activa`.
- Seis apps `ACTIVE`: tel354.base, m1, m2, m3, m4a y m5. M4a ya traduce la categoría de las firmas trojan-activity de R5 a FIRMA_MALICIOSA, sin cambios en su configuración.
- En `tel354:base`, SW-C1 con **35 reglas** (32 + la 190 + la 195 y la 220 de 1.0.0.1) y sin faltas; SW-C2 sigue con 33.

**Captura R5-G02:** `apps -s -a` y `tel354:base`.

---

## 4. SW-C1: comprobar el borde en el switch

En `root@sw-c1:~/tel354-campus-sdn#` ejecutar:

```bash
bash r5-perimetral/borde_sw_c1.sh --estado
```

Resultado esperado, en `Reglas OpenFlow del borde`:

| Prioridad | Coincidencia | Acción |
|---|---|---|
| 220 | `in_port=4, ip, nw_src=1.0.0.1` | `output:5` (solo al IDS) |
| 195 | `ip, nw_dst=1.0.0.1` | `output:5` (solo al IDS) |
| 190 | `ip` | `set_field:02:00:00:00:00:fd->eth_dst, output:4, output:5` |

*Tabla 2. Reglas del borde en SW-C1*

**Captura R5-G03:** la tabla de reglas.

---

## 5. IDS-Suricata y S-SERVICIOS

En `root@ids-suricata:~/tel354-campus-sdn#` ejecutar:

```bash
bash r5-perimetral/ids/cargar_r5.sh
systemctl --no-pager --lines=0 status ids-adapter | grep Active
```

Resultado esperado: `Suricata: active · firmas: 7 (R5: 4)` y el adaptador `active (running)`.

En `root@s-servicios:~/tel354-campus-sdn#` ejecutar:

```bash
bash r5-perimetral/dns/rpz.sh
dig +short @10.200.0.14 example.com
```

Resultado esperado: `Prueba: example.org -> status: NXDOMAIN · paideia -> 10.200.1.10 · example.com -> <una IP>` y, en la última línea, otra vez una IP para `example.com` (el DNS del campus resuelve nombres de Internet). `rpz.sh` deja a BIND solo con IPv4 y reenviando lo externo a 8.8.8.8 (el slice no tiene salida IPv6; otro DNS con `DNS_EXTERNO=<ip> bash r5-perimetral/dns/rpz.sh`).

**Captura R5-G04:** las dos salidas.

---

## 6. Primera salida a Internet desde un host

En `root@ubuntu-1:~/tel354-campus-sdn#` ejecutar:

```bash
bash r1-identidad/host/login.sh ens4          # alumno01 / Alumno2026!
ip -4 route show default
ping -c 4 1.1.1.1
curl -s -o /dev/null -w "HTTP %{http_code} en %{time_total} s\n" http://example.com
```

Resultado esperado: `default via 10.16.16.1 dev ens4` (el gateway del rol), el ping con respuesta y `HTTP 200`.

En Kali, `/etc/resolv.conf` no apunta al DNS del campus. Para las pruebas:

```bash
cp /etc/resolv.conf /root/resolv.conf.antes && echo "nameserver 10.200.0.14" > /etc/resolv.conf
```

Al terminar: `cp /root/resolv.conf.antes /etc/resolv.conf`.

En `root@sw-c1:~/tel354-campus-sdn#`, `bash r5-perimetral/borde_sw_c1.sh --estado`: los contadores del `masquerade`, del `accept` y de la 190 ya no están en cero.

**Captura R5-G05:** el login con la ruta por defecto, el ping y el curl, y los contadores en SW-C1.

> Si el ping no responde: en SW-C1, `tcpdump -eni wan0 -c 5 icmp` debe mostrar el paquete con destino `02:00:00:00:00:fd` (llega de OVS) y `tcpdump -ni ens3 -c 5 icmp` con origen `10.20.11.50` (sale con NAT). Si no llega a `wan0`, revisar la 190 (fase 4); si llega pero no sale por `ens3`, revisar `nft list chain inet filter forward`.

---

## 7. Plan de pruebas de R5

Formato igual al de R1 a R3: procedimiento, resultado esperado, capturas y PASS. Antes de cada caso hay que tener la sesión ACTIVA en el host atacante y M5 en el modo que pide el caso.

**Aviso (H7):** M5 cuenta como reincidencia un incidente descartado. Para que un caso no suba de nivel, usar una cuenta sin incidentes en las últimas 24 h (por ejemplo, alumno05, alumno10 o jp05) y anotar cuál se usó.

### R5-01 · Salida a Internet solo con sesión

| | |
|---|---|
| **Procedimiento** | En ubuntu-1, sin sesión: `ip -4 route show default` y `ping -c 2 -W 2 1.1.1.1`. Luego `login.sh ens4` y `python3 r5-perimetral/pruebas/pruebas_r5.py salida -n 20`. Por último, `curl -s -o /dev/null -w "%{speed_download}\n" "http://speed.cloudflare.com/__down?bytes=20000000"` (bytes/s; × 8 / 10⁶ = Mb/s) |
| **Esperado** | Sin sesión: sin ruta ni respuesta. Con sesión: 20/20 conexiones, falsos positivos 0 % y el tiempo medio de conexión. La velocidad es la que permita el slice |
| **Métricas** | Conexiones establecidas, falsos positivos (%), tiempo de conexión (ms), velocidad de descarga (Mb/s) |

### R5-02 · Bloqueo de una IP de la lista

| | |
|---|---|
| **Prerrequisito** | M5 en OBSERVACION (`onos-cli 1 tel354:r3-modo OBSERVACION`): se mide solo el borde |
| **Procedimiento** | En kali-1, con sesión: `python3 r5-perimetral/pruebas/pruebas_r5.py ip -n 20` y `ping -c 5 1.0.0.1`. En SW-C1: `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep -E "priority=(195\|220)"`. En el IDS: `grep 1005001 /var/log/suricata/eve.json \| tail -2` |
| **Esperado** | Bloqueadas 20/20 (100 %), el ping sin respuesta, `n_packets` de la 195 igual al número de intentos y alerta 1005001 con `in_iface` `ens4` (sensor edge-sw-c1). En ONOS, `IdsAlert sid 1005001` y un incidente en N0 con nivel calculado N1 (modo observación). Con `pruebas_r5.py salida` a 1.1.1.1, 20/20: el bloqueo es solo de la IP de la lista |
| **Métricas** | Tasa de bloqueo (%), falsos positivos (%) |

### R5-03 · Host zombi: detección del IDS y contención de M5

| | |
|---|---|
| **Prerrequisito** | M5 en ACTIVO (`onos-cli 1 tel354:r3-modo ACTIVO`); cuenta sin incidentes en 24 h |
| **Procedimiento** | En el IDS: `tail -f /var/log/suricata/eve.json \| grep --line-buffered 1005001`. En kali-1: `python3 r5-perimetral/pruebas/pruebas_r5.py ip -n 5` (anotar la hora de la primera conexión). En VM-CLUSTER: `onos-cli 1 tel354:incidentes \| head -3` y, en la instancia master de SW-A1, `onos-cli N "log:display" \| grep -E "IdsAlert\|M5"`. En SW-A1: `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep priority=300` |
| **Esperado** | Alerta 1005001 → `IdsAlert ... tipo FIRMA_MALICIOSA` → incidente N1 → regla 300 en SW-A1 con `nw_dst=1.0.0.1` y TCP 443, 900 s. El host sigue navegando a 1.1.1.1 |
| **Métricas** | Tiempo de detección = hora del `IdsAlert` − hora de la primera conexión. Tiempo de mitigación = hora de la regla 300 (log de M5) − hora del `IdsAlert` |
| **Al terminar** | `tel354:incidente-descartar --motivo fin_r5_03 <id>` y logout |

### R5-04 · Bloqueo de un dominio

| | |
|---|---|
| **Procedimiento** | En ubuntu-1, con sesión: `python3 r5-perimetral/pruebas/pruebas_r5.py dns`. En S-SERVICIOS: `tail -3 /var/log/named/rpz.log` |
| **Esperado** | `example.org` y `www.example.org` NXDOMAIN, `example.com` NOERROR. En `rpz.log`, la IP del host y `rpz QNAME NXDOMAIN rewrite example.org` |

### R5-05 · Dominio bloqueado sin pasar por el DNS del campus

| | |
|---|---|
| **Procedimiento** | En kali-1, con sesión y M5 en ACTIVO: `dig +short @8.8.8.8 example.org` y luego `curl -s -m 5 -o /dev/null -w "%{http_code}\n" -H "Host: example.org" http://$(dig +short @8.8.8.8 example.org \| head -1)/` |
| **Esperado** | El DNS externo responde (el filtro de dominios es del DNS del campus), pero la petición HTTP con `Host: example.org` dispara la 1005200 (trojan-activity) → M5 aplica N1 hacia esa IP. El IDS detecta la URL aunque el host evite el DNS del campus |
| **Al terminar** | Descartar el incidente y logout. example.org y example.com comparten IP: durante los 900 s de la N1, ese host tampoco llega a example.com por HTTP; usar otro host para R5-01 y R5-04 |

### R5-06 · Actualización de listas

| | |
|---|---|
| **Procedimiento** | En SW-C1: `python3 r5-perimetral/actualizar_listas.py`. Luego `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep -c priority=195` y, en VM-CLUSTER, `onos-cli 1 tel354:base` |
| **Esperado** | `Lista: L IP (1 locales, F de la fuente…)` y `SW-C1: L reglas 195 de L a los T ms del envío`. El IDS recarga las firmas y la RPZ se rehace. SW-C1 queda con 32 + 1 + 2L reglas |
| **Métricas** | L, reglas instaladas, tiempo de propagación hasta el switch (T) y tiempo de recarga del IDS (lo imprime `cargar_r5.sh`) |

Si la fuente no responde, el script sigue con las IP locales y lo avisa. Para volver a la lista de prueba: `python3 r5-perimetral/actualizar_listas.py --sin-fuente`.

### R5-07 · Escalabilidad de eventos y consumo de recursos

| | |
|---|---|
| **Prerrequisito** | M5 en OBSERVACION (se mide el borde y el IDS sin contener al host) |
| **Procedimiento** | En kali-1, con sesión: `hping3 -S -p 443 -i u1000 -c 20000 1.0.0.1` (≈ 1 000 conexiones maliciosas por segundo durante 20 s) y, a la vez, `python3 r5-perimetral/pruebas/pruebas_r5.py salida -n 20`. Durante el ataque: en el IDS, `top -b -n 3 -d 2 -p $(pidof suricata) \| grep suricata` y `journalctl -u ids-adapter --since "-1 min" \| grep -c OK`; en SW-C1, `top -b -n 3 -d 2 \| grep ovs-vswitchd`, `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep priority=195` y `cat /proc/sys/net/netfilter/nf_conntrack_count /proc/sys/net/netfilter/nf_conntrack_max`; en VM-CLUSTER, `onos-cli 1 "log:display" \| grep -c IdsAlert` |
| **Esperado** | La 195 cuenta los 20 000 paquetes y ninguno sale a Internet. Las alertas que llegan a ONOS quedan acotadas por el umbral de la firma (1 cada 10 s por origen) y el tope del adaptador (20/s), así que ONOS no se satura. El tráfico permitido sigue: 20/20 hacia 1.1.1.1 |
| **Métricas** | Solicitudes maliciosas por segundo procesadas sin degradar (≈ 1 000/s en la prueba), CPU de Suricata y de OVS, alertas por segundo hacia ONOS y ocupación de la tabla del NAT |

**Capturas:** «Captura R5-0X-n.» por caso, con el mismo formato del informe.

---

## 8. Análisis cuantitativo (para el informe)

| Magnitud | Expresión | Valor |
|---|---|---|
| Reglas en SW-C1 | R = 32 + 1 (190) + 2L | L = 1: 35 · L = 256 (tope): 545, el 53 % de las 1 024 entradas del PICA8 P-3922 |
| Reglas en SW-C2 y acceso | Sin cambios | 33 y 30 a 36: el borde vive solo en SW-C1 |
| Crecimiento | O(N_pab + D_c + L): no depende de las sesiones | Cada pabellón suma 9 reglas al core; cada IP de la lista, 2 |
| Lista más grande | Con L > 256 se recorta (lo avisa `tel354:base`); una lista mayor necesitaría otro mecanismo: trabajo futuro | Feodo Tracker «recommended» suele estar muy por debajo del tope |
| Tráfico hacia el IDS | La 190 copia todo lo que sale a Internet: carga del IDS = tráfico de subida | Se mide en R5-07 |
| Eventos hacia ONOS | ≤ min(orígenes × 0,1/s, 20/s): umbral de la firma y tope del adaptador | Medido en R5-07 |
| Conexiones del NAT | Usuarios máx. ≈ nf_conntrack_max ÷ conexiones por usuario | Con el valor medido en R5-07 y, por ejemplo, 50 conexiones por usuario |
| Detección y mitigación | t_det = t_IdsAlert − t_1ª conexión · t_mit = t_regla 300 − t_IdsAlert | Medidos en R5-03 |
| Actualización | T = envío de la network config → L reglas en el switch | Medido en R5-06 |

*Tabla 3. Métricas de R5*

---

## 9. Volver atrás

En orden inverso, solo lo que haga falta:

| Dónde | Comando |
|---|---|
| Hosts | Hacer logout. Para entrar sin ruta a Internet: `TEL354_INTERNET=0 bash r1-identidad/host/login.sh <if>` |
| S-SERVICIOS | `bash r5-perimetral/dns/rpz.sh --quitar` |
| IDS | `bash r5-perimetral/ids/cargar_r5.sh --quitar` |
| VM-CLUSTER | Desde `/root/tel354-campus-sdn.anterior`: `instalar_base.sh`, `instalar_m1.sh`, `instalar_m2.sh` e `instalar_r3.sh m3 m4a m5` (la v10.4 vuelve sin 190 en SW-C1) |
| SW-C1 | `bash r5-perimetral/borde_sw_c1.sh --borrar` |

*Tabla 4. Vuelta a la v10.4*

## 10. Después de reiniciar SW-C1

`wan0` queda guardado en OVS, pero su IP, la ruta, el vecino fijo y las reglas nft no. Basta con `bash r5-perimetral/borde_sw_c1.sh` (es idempotente). Si se recrea br0 con `ovs_switch.sh SW-C1`, `wan0` desaparece: correr `borde_sw_c1.sh` de nuevo. `ovs_switch.sh` ya no intenta agregarlo como interfaz física.

## 11. Archivos de la v10.5

| Archivo | Cambio |
|---|---|
| `comun/onos-app-base/…/Regimen.java`, `Regla.java`, `Traductor.java`, `BaseConfig.java`, `BaseManager.java` | M8: la 190 reescribe la MAC si la salida la trae; reglas 195 y 220; lista `bloqueo` en la network config (tope 256); coincidencia por IP de origen |
| `comun/onos-app-base/gen_base_netcfg.py`, `comun/config/topologia_slice.json` | SW-C1: `salida` 4, `salida_mac` y el puerto 4 `wan0` (interno); lee `r5-perimetral/listas/ip_bloqueadas.txt` |
| `comun/topo/slice/ovs_switch.sh`, `mapear_enlaces.py` | Saltan los puertos internos |
| `r1-identidad/host/login.sh`, `wpa_accion.sh` | Ruta por defecto por el gateway del rol si el host no tiene otra (`TEL354_INTERNET=0` la desactiva) |
| `r3-ataques-encubiertos/ids/instalar_ids.sh` | Si existe `r5.rules`, la incluye al reinstalar el IDS |
| `r5-perimetral/*` | `borde_sw_c1.sh`, `actualizar_listas.py`, `ids/cargar_r5.sh`, `dns/rpz.sh`, `pruebas/pruebas_r5.py`, listas y README |
| Pruebas | `RegimenPrueba` (borde, 300 IP con tope y cookies únicas) y escenario E19 del banco |

*Tabla 5. Cambios de la v10.5*
