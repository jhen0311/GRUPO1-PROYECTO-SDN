# Guía breve de despliegue del piloto en el slice del LAB6

**TEL354 · PUCP 2026-2 · Grupo 01 · Versión 1.1 (zip v8) · 15/11/2026**

Esta guía deja el piloto listo para las pruebas: desde copiar el zip a cada VM hasta tener el clúster de ONOS, los cuatro switches, los servidores, el IDS, la auditoría y los hosts funcionando. No incluye pruebas: las comprobaciones básicas (login, reglas instaladas, viaje de un paquete y monitoreo) están en el Anexo A. La explicación de cada paso y el plan de pruebas completo están en la guía detallada (`docs/GUIA_LAB6.md`). La guía de la topología anterior (slice del LAB5) es `docs/GUIA_LAB5.md`.

**Cómo leer los comandos.** Antes de cada bloque se indica la VM y el prompt (el hostname de cada VM está en la Tabla 1). Los bloques van sin `sudo`: se trabaja como root, ya sea con `sudo -i` en la VM o con `ssh root@<vm>` desde el bastión sw-c1 (Fase 0). En PowerShell, un comando por línea. `vX` es la versión del zip recibido (por ejemplo, `v8`).

**La gestión no se toca.** La interfaz de gestión de cada VM (`ens3`; `eth0` en las Kali; en sw-c1, `ens4`, y además `ens3`, que es la WAN del VNRT) no la configura, limpia ni agrega a un bridge ningún script del proyecto. `ovs_switch.sh` rechaza cualquier interfaz con IPv4 o con la ruta por defecto, y `mapear_enlaces.py` descarta las que tienen IP en 192.168.100.0/24.

## 1. VMs y accesos

Todas las VMs se administran por la red de gestión fuera de banda (192.168.100.0/24, Tabla 2 del informe previo) a través del bastión **sw-c1**. Desde tu equipo, con la VPN del VNRT, se entra a sw-c1 por `10.20.11.50:22` y a cada VM por el puerto `22XX` de esa misma IP (port forwarding de `nftables`); desde sw-c1 se salta a cualquier VM por su nombre (`ssh root@sw-a1`).

| VM (hostname) | Función | Interfaces de datos | IP de datos | Gestión | Puerto en 10.20.11.50 |
|---|---|---|---|---|---|
| vm-cluster | 3 ONOS 2.7 + 3 Atomix (Docker), M6 | ens4 → SW-C1 (E4), ens5 → SW-C2 (E5) | 172.16.0.10 (host), .11–.13 (onos-1..3) | ens3 · .10 | 2210 |
| sw-c1 | Core 1 (`of:00000000000000c1`) y bastión | ens5–ens8 → puertos OF 1, 2, 3 y 5 | LOCAL 172.16.0.21 | ens4 · .1 (ens3 = WAN del VNRT) | 22 |
| sw-c2 | Core 2 (`of:00000000000000c2`) | ens4–ens11 → puertos OF 1–8 | LOCAL 172.16.0.22 | ens3 · .2 | 2202 |
| sw-a1 | Acceso, pabellón 1 (`of:0000000000000001`) | ens4–ens6 → puertos OF 1–3 | LOCAL 172.16.0.23 | ens3 · .3 | 2203 |
| sw-a2 | Acceso, pabellón 2 (`of:0000000000000002`) | ens4–ens6 → puertos OF 1–3 | LOCAL 172.16.0.24 | ens3 · .4 | 2204 |
| s-servicios | Kea DHCP, DNS, gestión TI | ens4 → SW-C2 puerto 4 | 10.200.0.5, .13, .14 | ens3 · .31 | 2231 |
| s-identidad | FreeRADIUS, OpenLDAP, PostgreSQL | ens4 → SW-C2 puerto 5 | 10.200.3.10, .11, .12 | ens3 · .32 | 2232 |
| s-recursos | Recursos del campus | ens4 → SW-C2 puerto 6 | 10.200.1.10, .20, .30, .40 | ens3 · .33 | 2233 |
| s-cursos | Recursos de cursos | ens4 → SW-C2 puerto 7 | 10.200.2.10, .20, .30 | ens3 · .34 | 2234 |
| ids-suricata | Suricata + adaptador → M4a | una ← SW-C1 puerto 5 (E17, espejo) y otra ↔ SW-C2 puerto 8 (E11 + E12: espejo y alertas) | 10.200.0.20 (la de SW-C2) | ens3 · .20 | 2220 |
| ubuntu-1 | Usuario del pabellón 1 (alumno01) | ens4 → SW-A1 | La da el login | ens3 · .41 | 2241 |
| kali-1 | Atacante del pabellón 1 (alumno02) | eth1 → SW-A1 | La da el login | eth0 · .42 | 2242 |
| ubuntu-2 | Usuario del pabellón 2 (docente01) | ens4 → SW-A2 | La da el login | ens3 · .43 | 2243 |
| kali-2 | Usuario del pabellón 2 (jp01) | eth1 → SW-A2 | La da el login | eth0 · .44 | 2244 |

*Tabla 1. VMs del piloto en el slice real (v8). La correspondencia exacta interfaz ↔ enlace de cada switch y del IDS se confirma en la Fase 2 con `mapear_enlaces.py`, que corrige `comun/config/topologia_slice.json` y `slice.env`.*

**Diferencias del slice con el informe previo** (se documentan, no cambian el diseño): en sw-c1 la gestión va por `ens4` y `ens3` es la WAN del VNRT, por eso el bridge de SW-C1 no tiene puerto WAN (la salida por defecto a Internet, F10, queda pendiente y con ella el espejo del edge); el slice no trae el enlace E12, así que el IDS usa un solo enlace con SW-C2 para el espejo y sus alertas; en las Kali las interfaces son `eth0`/`eth1`. Los hosts no tienen ruta por defecto en la gestión y el NAT de sw-c1 los excluye.

## 2. Fase 0 · Acceso root desde el bastión y copia del zip

Se hace una sola vez. A partir de aquí todo se reparte y se ejecuta desde sw-c1, sin escribir contraseñas.

En `root@sw-c1:~#` ejecutar (pide la contraseña de `sudo` una vez por VM; en las Kali, con su usuario):

```bash
for h in sw-c2 sw-a1 sw-a2 vm-cluster ids-suricata s-servicios s-identidad s-recursos s-cursos ubuntu-1 ubuntu-2; do echo "== $h"; ssh -t ubuntu@$h 'sudo install -d -m 700 /root/.ssh && sudo install -m 600 ~/.ssh/authorized_keys /root/.ssh/authorized_keys'; done
for h in kali-1 kali-2; do echo "== $h"; ssh -t kali@$h 'sudo install -d -m 700 /root/.ssh && sudo install -m 600 ~/.ssh/authorized_keys /root/.ssh/authorized_keys'; done
for h in sw-c2 sw-a1 sw-a2 vm-cluster ids-suricata s-servicios s-identidad s-recursos s-cursos ubuntu-1 kali-1 ubuntu-2 kali-2; do ssh -o BatchMode=yes root@$h hostname; done
```

Resultado esperado: los 13 hostnames, sin pedir contraseña (la llave del bastión ya estaba en cada usuario de la imagen; ver el criterio 9).

Desde tu equipo (PowerShell), en la carpeta del zip:

```powershell
scp tel354-campus-sdn-vX.zip ubuntu@10.20.11.50:
```

En `root@sw-c1:~#` ejecutar para descomprimirlo en sw-c1 y repartirlo a las otras 13 VMs:

```bash
cp /home/ubuntu/tel354-campus-sdn-vX.zip /root/
D='cd /root && rm -rf tel354-campus-sdn.anterior; [ -d tel354-campus-sdn ] && mv tel354-campus-sdn tel354-campus-sdn.anterior; python3 -m zipfile -e tel354-campus-sdn-vX.zip /root/ && echo "$(hostname): listo"'
bash -c "$D"
for h in sw-c2 sw-a1 sw-a2 vm-cluster ids-suricata s-servicios s-identidad s-recursos s-cursos ubuntu-1 kali-1 ubuntu-2 kali-2; do scp -q /root/tel354-campus-sdn-vX.zip root@$h:/root/ && ssh root@$h "$D"; done
```

Resultado esperado: 14 líneas `<hostname>: listo`. El repositorio queda en `/root/tel354-campus-sdn` de cada VM.

## 3. Fase 1 · Preparación común y paquetes

En `root@sw-c1:~#` ejecutar para desactivar las actualizaciones automáticas en las 14 VMs (una actualización nocturna reinicia `systemd-networkd` y reaplica netplan sobre las interfaces de datos; ya pasó en el LAB5):

```bash
systemctl disable --now unattended-upgrades apt-daily.timer apt-daily-upgrade.timer 2>/dev/null; true
for h in sw-c2 sw-a1 sw-a2 vm-cluster ids-suricata s-servicios s-identidad s-recursos s-cursos ubuntu-1 kali-1 ubuntu-2 kali-2; do ssh root@$h 'systemctl disable --now unattended-upgrades apt-daily.timer apt-daily-upgrade.timer 2>/dev/null; echo "$(hostname): ok"'; done
```

**Paquetes.** En cada VM de infraestructura, en `root@<VM>:~/tel354-campus-sdn#`, ejecutar `apt update` y luego la línea de su tipo (salen a Internet por el NAT de sw-c1):

| VM | Comando |
|---|---|
| vm-cluster | `DEBIAN_FRONTEND=noninteractive apt install -y docker.io openjdk-11-jdk maven jq sshpass python3-requests python3-psycopg2 postgresql-client` |
| sw-c1, sw-c2, sw-a1, sw-a2 | `DEBIAN_FRONTEND=noninteractive apt install -y openvswitch-switch tcpdump` |
| s-identidad | `DEBIAN_FRONTEND=noninteractive apt install -y postgresql postgresql-client slapd ldap-utils freeradius freeradius-ldap freeradius-postgresql kea-admin openssl` |
| s-servicios | `DEBIAN_FRONTEND=noninteractive apt install -y kea-dhcp4-server kea-ctrl-agent bind9 dnsutils curl jq` |
| s-recursos, s-cursos | `DEBIAN_FRONTEND=noninteractive apt install -y tcpdump` |
| ids-suricata | `DEBIAN_FRONTEND=noninteractive apt install -y suricata jq tcpdump` |
| ubuntu-1, ubuntu-2 | `DEBIAN_FRONTEND=noninteractive apt install -y wpasupplicant isc-dhcp-client nmap dnsutils netcat-openbsd curl tcpdump` |
| kali-1, kali-2 | `DEBIAN_FRONTEND=noninteractive apt install -y wpasupplicant isc-dhcp-client nmap hping3 dsniff dnsutils netcat-openbsd curl tcpdump python3-scapy` |

*Tabla 2. Paquetes por VM.*

En s-identidad y s-servicios, después del `apt install`, ejecutar `systemctl stop freeradius kea-dhcp4-server kea-ctrl-agent 2>/dev/null; true`: arrancan con la configuración de fábrica y se configuran más adelante.

**Hosts: salida temporal para instalar.** Por diseño, los hosts no salen a Internet por la gestión. Para instalar sus paquetes se abre una salida temporal y se cierra al terminar. En `root@sw-c1:~#` ejecutar:

```bash
nft insert rule inet filter forward iifname "ens4" oifname "ens3" ip saddr 192.168.100.41-192.168.100.44 accept
nft insert rule ip nat postrouting oifname "ens3" ip saddr 192.168.100.41-192.168.100.44 masquerade
```

En cada host, en `root@<host>:~#`, ejecutar (en las Ubuntu el DNS de la gestión se fija también de forma temporal):

```bash
ip route add default via 192.168.100.1
command -v resolvectl >/dev/null && resolvectl dns ens3 8.8.8.8
apt update && <línea de la Tabla 2>
ip route del default
command -v resolvectl >/dev/null && resolvectl revert ens3
```

Al terminar los cuatro, en `root@sw-c1:~#` ejecutar `nft -f /etc/nftables.conf` (recarga las reglas originales, sin la salida temporal) y comprobar con `nft list ruleset | grep -c 192.168.100.41` que el resultado es 2 (solo las exclusiones).

## 4. Fase 2 · Switches

**Antes de crear los bridges: qué interfaz va a cada enlace.** El slice filtra LLDP, así que la correspondencia se descubre con `mapear_enlaces.py`: todas las VMs anuncian por sus interfaces de datos una trama de difusión con su nombre y los cuatro switches anotan quién les llega por cada interfaz. Nunca usa la red de gestión. En `root@sw-c1:~/tel354-campus-sdn#` ejecutar:

```bash
M=comun/topo/slice/mapear_enlaces.py
for h in vm-cluster ids-suricata s-servicios s-identidad s-recursos s-cursos ubuntu-1 kali-1 ubuntu-2 kali-2 sw-c2 sw-a1 sw-a2; do ssh root@$h "python3 - anunciar 45" < $M >/dev/null 2>&1 & done
python3 $M anunciar 45 >/dev/null 2>&1 &
sleep 5
for h in sw-c2 sw-a1 sw-a2; do ssh root@$h "python3 - escuchar 30" < $M > /tmp/mapa-$h.json & done
python3 $M escuchar 30 > /tmp/mapa-sw-c1.json
wait
python3 $M comparar /tmp/mapa-*.json
```

Resultado esperado: una línea por puerto OpenFlow con su `nic real` y el vecino (`ok` o `CAMBIA`), las MAC de los servidores y del IDS, y qué interfaz del IDS va a cada core. Si algo sale `CAMBIA`, corregir y repartir la configuración:

```bash
python3 $M comparar /tmp/mapa-*.json --aplicar
for h in sw-c2 sw-a1 sw-a2 vm-cluster ids-suricata s-servicios s-identidad s-recursos s-cursos ubuntu-1 kali-1 ubuntu-2 kali-2; do scp -q comun/config/topologia_slice.json comun/config/slice.env root@$h:/root/tel354-campus-sdn/comun/config/ && echo "$h: config actualizada"; done
```

Si la interfaz del IDS que va a SW-C2 no es la que tiene 10.200.0.20 en su netplan, se corrige en la Fase 3.

**Crear los bridges.** En `root@sw-c1:~/tel354-campus-sdn#` ejecutar primero en modo de prueba (no toca nada) y luego de verdad, en los cuatro switches:

```bash
for h in sw-a1 sw-a2 sw-c2; do echo "== $h"; ssh root@$h "cd /root/tel354-campus-sdn && bash comun/topo/slice/ovs_switch.sh ${h^^} --ver"; done
bash comun/topo/slice/ovs_switch.sh SW-C1 --ver
```

Resultado esperado: en cada uno, `Interfaces verificadas: ninguna es de gestión ni tiene IPv4.` `ovs_switch.sh` se niega a usar una interfaz con IPv4 o con la ruta por defecto, así que en sw-c1 nunca toca `ens3` (WAN) ni `ens4` (gestión). Luego:

```bash
for h in sw-a1 sw-a2 sw-c2; do echo "== $h"; ssh root@$h "cd /root/tel354-campus-sdn && bash comun/topo/slice/ovs_switch.sh ${h^^}"; done
bash comun/topo/slice/ovs_switch.sh SW-C1
```

Resultado esperado: `br0` con los puertos de la Tabla 1 (por ejemplo, `1(ens5)`, `2(ens6)`, `3(ens7)` y `5(ens8)` en SW-C1; `1(ens4)` a `8(ens11)` en SW-C2) y los tres controladores con `is_connected: false`: el clúster aún no existe. La gestión no cambia: `ssh root@sw-a1 hostname` sigue respondiendo.

**¿Pasa EAPOL por los enlaces de los hosts?** Decide si los hosts usan túneles (Fase 9). En `root@sw-a1:~#` ejecutar, con la interfaz del puerto 2 de SW-A1 (la de Ubuntu-1 en la Tabla 1, `ens5` salvo que la Fase 2 diga otra):

```bash
timeout 30 tcpdump -eni ens5 -c 3 ether proto 0x888e
```

Mientras corre, en `root@ubuntu-1:~#` ejecutar:

```bash
python3 -c "import socket,time; s=socket.socket(socket.AF_PACKET,socket.SOCK_RAW); s.bind(('ens4',0)); m=bytes.fromhex(open('/sys/class/net/ens4/address').read().strip().replace(':','')); [s.send(bytes.fromhex('0180c2000003')+m+bytes.fromhex('888e01010000')+bytes(46)) or time.sleep(1) for _ in range(3)]"
```

Si `tcpdump` muestra `3 packets captured` (EAPOL start), el slice reenvía 802.1X: **opción A**, sin túneles. Si termina con `0 packets captured`, se usan los túneles VXLAN. Anotar el resultado.

## 5. Fase 3 · Red de datos de los servidores y del IDS

Las IP de datos y sus rutas ya están en el netplan de cada servidor (persistentes). Falta el ARP estático del gateway virtual (`10.200.x.1` → `02:00:00:00:00:c8`): en el core no hay router y las reglas de SW-C2 reescriben la MAC de destino. `red_servidor.sh` lo agrega sin cambiar lo demás (es idempotente). En `root@sw-c1:~#` ejecutar:

```bash
for h in s-servicios s-identidad s-recursos s-cursos; do ssh root@$h "cd /root/tel354-campus-sdn && bash comun/topo/slice/red_servidor.sh ${h^^} ens4"; done
ssh root@ids-suricata 'cd /root/tel354-campus-sdn && source comun/config/slice.env && ip -br addr show $IDS_IF_ALERTAS && bash comun/topo/slice/red_servidor.sh IDS-Suricata $IDS_IF_ALERTAS'
```

Resultado esperado: cada servidor con sus IP y la línea `10.0.0.0/8 y 172.16.0.0/16 por 10.200.x.1 (02:00:00:00:00:c8)`. En el IDS, `10.200.0.20` debe estar en `IDS_IF_ALERTAS` (la interfaz que va a SW-C2 según la Fase 2); si el netplan la tiene en la otra, se mueve ahí y se aplica con `netplan apply` antes de este paso. Las MAC ya quedaron anotadas en la Fase 2 (`python3 comun/config/fijar_mac.py --ver` en vm-cluster muestra `Faltan: ninguna`). El ARP estático no es persistente (Anexo B).

## 6. Fase 4 · S-IDENTIDAD

En `root@S-IDENTIDAD:~/tel354-campus-sdn#` ejecutar:

```bash
bash scripts/gen_certs.sh
python3 comun/db/gen_usuarios.py
bash comun/db/setup_db.sh
bash r1-identidad/servicios/ldap/setup_ldap.sh
bash r1-identidad/servicios/radius/setup_radius.sh
systemctl enable freeradius && systemctl restart freeradius
install -m 644 -o $SUDO_USER /etc/tel354/certs/ca.pem /home/$SUDO_USER/ca.pem
systemctl is-active postgresql slapd freeradius
```

Resultado esperado: `PostgreSQL … configurado y en marcha en 10.200.3.12:5432` y los tres servicios `active`.

**Distribuir `ca.pem`.** En PowerShell ejecutar (la primera línea lo trae a tu equipo; las demás lo llevan a VM-CLUSTER y a los cuatro hosts):

```powershell
scp -P <P_SIDEN> ubuntu@<IP_GATEWAY>:ca.pem .
scp -P <P_CLUSTER> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_U1> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_K1> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_U2> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_K2> ca.pem ubuntu@<IP_GATEWAY>:
```

En cada una de esas cinco VMs, en `root@<VM>:~/tel354-campus-sdn#`, ejecutar:

```bash
mkdir -p /etc/tel354/certs && install -m 644 /home/$SUDO_USER/ca.pem /etc/tel354/certs/ca.pem
```

## 7. Fase 5 · DNS y recursos

En `root@S-SERVICIOS:~/tel354-campus-sdn#` ejecutar:

```bash
bash scripts/servicios/setup_dns.sh
```

Resultado esperado: `named: active · paideia -> 10.200.1.10`.

En `root@S-RECURSOS:~/tel354-campus-sdn#` ejecutar (y lo mismo en S-CURSOS):

```bash
systemd-run --unit tel354-recursos -p WorkingDirectory=$PWD python3 -u scripts/servicios/recursos.py --json comun/config/recursos_slice.json
sleep 2; journalctl -u tel354-recursos --no-pager | grep -E "\[ok\]|activos"
```

Resultado esperado: en S-RECURSOS, `[ok]` para 10.200.1.x; en S-CURSOS, para 10.200.2.x. Los puertos 22 los atiende el `sshd` de la VM.

## 8. Fase 6 · VM-CLUSTER: compilación, clúster y apps

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar para compilar (la primera vez Maven descarga las dependencias de ONOS 2.7.0, unos minutos):

```bash
export JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64
for d in comun/tel354-api comun/onos-app-base r1-identidad/onos-app-m1 r2-autorizacion/onos-app-m2 \
         r3-ataques-encubiertos/onos-app-m3 r3-ataques-encubiertos/onos-app-m4a r3-ataques-encubiertos/onos-app-m5; do
  (cd $d && mvn -q -U clean install -DskipTests -Dcheckstyle.skip > /root/mvn-${d##*/}.log 2>&1) && echo "OK $d" || echo "FALLA $d (/root/mvn-${d##*/}.log)"
done
```

Resultado esperado: siete `OK`.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar para crear el clúster (las interfaces hacia SW-C1 y SW-C2 son `IF_SWC1=ens4` e `IF_SWC2=ens5` de `slice.env`):

```bash
grep -E "^IF_SWC" comun/config/slice.env; ip -br link | grep -vE "lo|docker|veth|br-"
bash comun/cluster/cluster.sh crear
until curl -sf -u onos:rocks http://192.168.200.11:8181/onos/v1/applications >/dev/null; do sleep 10; done; sleep 60
bash comun/cluster/cluster.sh estado
```

Resultado esperado: los tres nodos `READY` y los cuatro switches `disponible`. En los switches, `ovs-vsctl --columns=target,is_connected,role list controller` muestra las tres sesiones conectadas. `cluster.sh` agrega en el host y en cada contenedor la ruta a 10.200.0.0/16 por el gateway virtual del plano de control 172.16.0.1 con su ARP estático (`02:00:00:00:00:c8`); en el host convive con la ruta 10.0.0.0/8 del netplan.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` comprobar las MAC (las anotó `mapear_enlaces.py` en la Fase 2; si falta alguna, `fijar_mac.py <servidor> <mac>`):

```bash
python3 comun/config/fijar_mac.py --ver
```

Resultado esperado: `Faltan: ninguna`.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar para instalar las apps en orden:

```bash
bash comun/tel354-api/instalar_api.sh --sin-compilar
bash comun/onos-app-base/instalar_base.sh --sin-compilar
sleep 20; ping -c 3 10.200.3.12
bash r1-identidad/onos-app-m1/instalar_m1.sh --sin-compilar
bash r3-ataques-encubiertos/instalar_r3.sh --sin-compilar m2 m3 m4a m5
onos-cli todos tel354:base
```

Resultado esperado: cada app `ACTIVE | versión 2.0.0`; el `ping` a PostgreSQL responde (el plano in-band ya cruza SW-C1 y SW-C2 con las reglas de M8); y entre las tres instancias, `tel354:base` muestra los cuatro switches (cada instancia muestra los suyos):

| switch | rol | uplink | hosts | reglas | meters |
|---|---|---|---|---|---|
| of:0000000000000001 | acceso 1 | 1 | [2,3] | 7/7 | 2/2 |
| of:0000000000000002 | acceso 2 | 1 | [2,3] | 7/7 | 2/2 |
| of:00000000000000c1 | core | - | [] | 37/37 | - |
| of:00000000000000c2 | core | - | [] | 38/38 | - |

*Tabla 3. Régimen base del piloto: en cada core, 9 × 2 pabellones + 18 destinos fijos (14 IP de servidores y 4 del plano de control) + drop, y en SW-C2 además la salida por defecto hacia SW-C1 (SW-C1 no la tiene mientras no haya puerto WAN en su bridge: v8, salida 0). Con túneles, los puertos 2 y 3 de los switches de acceso pasan a ser `vx-h*` con los mismos números.*

## 9. Fase 7 · Kea (S-SERVICIOS)

Kea guarda los leases en PostgreSQL (S-IDENTIDAD): se configura cuando el fabric ya los une.

En `root@S-SERVICIOS:~/tel354-campus-sdn#` ejecutar:

```bash
ping -c 3 10.200.3.12
bash r1-identidad/servicios/kea/setup_kea.sh ens4
curl -s -X POST -H "Content-Type: application/json" -d '{"command":"version-get","service":["dhcp4"]}' http://10.200.0.13:8000/ | jq -r '.[0].result'
```

Resultado esperado: el `ping` responde, `kea-dhcp4 active`, `kea-ctrl-agent active` y `0`.

## 10. Fase 8 · M6 (VM-CLUSTER) e IDS (IDS-Suricata)

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
bash r3-ataques-encubiertos/m6-auditoria/instalar_m6.sh
```

Resultado esperado: `conexión OK` y `m6-auditoria` en `active (running)`.

En `root@IDS-Suricata:~/tel354-campus-sdn#` ejecutar:

```bash
bash r3-ataques-encubiertos/ids/instalar_ids.sh
```

Resultado esperado: `suricata` e `ids-adapter` en `active (running)` y `Interfaces: ens4 ens5 · Reglas: 3 · Destino: http://172.16.0.13:8181/…`.

## 11. Fase 9 · Hosts

En `root@<host>:~/tel354-campus-sdn#` (Ubuntu-1, Kali-1, Ubuntu-2 y Kali-2) ejecutar:

```bash
ip -br addr
ls /etc/tel354/certs/ca.pem
```

En las Kali la gestión es `eth0` y los datos `eth1`: declararlo antes de cualquier otro paso con `mkdir -p /etc/tel354 && echo eth0 > /etc/tel354/if_gestion`, y usar `eth1` donde abajo dice `ens4` (por ejemplo, `tunel_vxlan.sh host 2 eth1` o `login.sh eth1`).

**Opción A (EAPOL pasa, Fase 2).** En cada host ejecutar `ip addr flush dev ens4 scope global; ip link set ens4 up`. El login se hace con `login.sh ens4`.

**Con túneles (EAPOL no pasa).** Primero el lado del switch, en `root@SW-A1:~/tel354-campus-sdn#` y `root@SW-A2:~/tel354-campus-sdn#`:

```bash
bash comun/topo/slice/tunel_vxlan.sh SW-A1
```

(en SW-A2, `SW-A2`). Luego cada host con su número de par: Ubuntu-1 = 1, Kali-1 = 2, Ubuntu-2 = 3, Kali-2 = 4. En `root@Ubuntu-1:~/tel354-campus-sdn#` ejecutar:

```bash
bash comun/topo/slice/tunel_vxlan.sh host 1
```

Resultado esperado: `vx-swa1 listo` (en el pabellón 2, `vx-swa2`). El login se hace con `login.sh` sin argumento (toma el túnel). Los túneles no son persistentes: se vuelven a montar tras reiniciar una VM (Anexo B).

## 12. Estado final

| Dónde | Comando | Resultado esperado |
|---|---|---|
| VM-CLUSTER | `bash comun/cluster/cluster.sh estado` | 3 nodos READY; 4 switches disponibles |
| VM-CLUSTER | `onos-cli 1 links` | 6 enlaces (SW-A1↔SW-C1, SW-C1↔SW-C2, SW-C2↔SW-A2, en ambos sentidos) |
| VM-CLUSTER | `onos-cli 1 "apps -a -s"` | `tel354.api`, `base`, `m1`, `m2`, `m3`, `m4a` y `m5` ACTIVE |
| VM-CLUSTER | `onos-cli todos tel354:base` | Tabla 3 |
| VM-CLUSTER | `onos-cli todos tel354:m2` | Tabla 1 completa en SW-A1 y SW-A2 |
| VM-CLUSTER | `systemctl is-active m6-auditoria` | `active` |
| S-IDENTIDAD | `systemctl is-active postgresql slapd freeradius` | `active` ×3 |
| S-SERVICIOS | `systemctl is-active kea-dhcp4-server kea-ctrl-agent named` | `active` ×3 |
| S-RECURSOS, S-CURSOS | `systemctl is-active tel354-recursos` | `active` |
| IDS-Suricata | `systemctl is-active suricata ids-adapter` | `active` ×2 |
| Hosts | `ip -br addr` | Opción A: `ens4` UP sin IPv4. Túnel: `vx-swaN` UP |

*Tabla 4. El piloto queda listo para las pruebas.*

## Anexo A. Comprobaciones básicas

Ventanas sugeridas: el host; VM-CLUSTER con `onos-logs -f "M1|M2|M4a|M5|M7|M8"`; y el switch de acceso del host.

### A1. Login y sesión

En `root@Ubuntu-1:~/tel354-campus-sdn#` ejecutar (con túnel, sin argumento; con la opción A, `ens4`):

```bash
bash r1-identidad/host/login.sh
curl -s http://10.200.1.10:443/
```

Usuario `alumno01`, contraseña `Alumno2026!`. Resultado esperado: IP `10.16.17.y/20`, gateway `10.16.16.1`, y el Campus Virtual responde `Campus Virtual (HTTPS)`. En el log: EAPOL-Start, Access-Accept, AUTENTICADA, DHCP y ACTIVA. En VM-CLUSTER, `onos-cli todos tel354:sesiones` muestra la sesión. Los demás: Kali-1 `alumno02` / `Alumno2026!` (10.16.17.y), Ubuntu-2 `docente01` / `Docente2026!` (10.16.50.y), Kali-2 `jp01` / `Jp2026!` (10.16.34.y).

### A2. Reglas instaladas en el switch de acceso

En `root@SW-A1:~#` ejecutar:

```bash
ovs-ofctl -O OpenFlow13 dump-flows br0 --no-stats
ovs-ofctl -O OpenFlow13 dump-meters br0 | grep -c meter=
```

Qué buscar, por tabla y prioridad: Tabla 0: 900 (EAPOL → controlador), 800 por puerto de host con `meter:`, 600 (uplink → Tabla 2), 525 y 505 de la sesión (con el mismo `meter:` que la 800 de su puerto), 520 (binding MAC + IP → push VLAN 101 → Tabla 1) y 10 (drop). Tabla 1 (M2): 100 por permiso del rol, 60 (DNS), 58/57 (cuarentena), 55 (captura con meter), 50 y 0. Tabla 2: 200 y 190 de la sesión (hacia el host), 200 a 10.200.0.0/16 y 180 (pop VLAN → uplink). Qué app instaló cada regla lo muestra ONOS: en VM-CLUSTER, `onos-cli 1 "flows -s any of:0000000000000001"` (columna `appId`: `tel354.m7`, `tel354.m8`, `tel354.m2`, `tel354.m1`, `tel354.m5`).

### A3. Viaje de un paquete (Ubuntu-1 → Campus Virtual)

Con la sesión de A1 abierta, se mira qué regla atiende el paquete en cada salto, antes y después de una petición. En cada switch (SW-A1, SW-C1, SW-C2) ejecutar:

```bash
ovs-ofctl -O OpenFlow13 dump-flows br0 | grep -E "priority=(520|600)|nw_dst=10\.(200\.0\.0/16|200\.1\.10|16\.17\.)|dl_vlan=101" | sed -E 's/.*(table=[0-9]+).*(n_packets=[0-9]+).*(priority=[0-9]+)(,[^ ]*) actions=(.*)/\1 \3 \2 \4 -> \5/'
```

En Ubuntu-1, `curl -s http://10.200.1.10:443/`, y repetir el comando en los tres switches.

| Salto | Switch | Regla que sube su `n_packets` | Acción |
|---|---|---|---|
| 1 | SW-A1 | T0 520 (sesión) → T1 100 (permiso ALUMNO → 10.200.1.10:443) → T2 200 (10.200.0.0/16) | push VLAN 101, luego pop VLAN → puerto 1 |
| 2 | SW-C1 | T0 200 `nw_dst=10.200.1.10` | → puerto 2 (hacia SW-C2) |
| 3 | SW-C2 | T0 200 `nw_dst=10.200.1.10` | MAC de S-RECURSOS → puerto 6 y copia al puerto 8 (IDS) |
| 4 (vuelta) | SW-C2 | T0 200 `nw_dst=10.16.17.0/24` | push VLAN 101 → puerto 2 |
| 5 | SW-C1 | T0 210 `dl_vlan=101` | → puerto 1 (SW-A1) |
| 6 | SW-A1 | T0 600 (uplink) → T2 200 de la IP del host | pop VLAN, MAC del host → su puerto |

*Tabla A1. Camino de ida y vuelta.*

Para ver el paquete en el servidor y en el IDS: en S-RECURSOS, `timeout 20 tcpdump -ni ens4 -c 4 port 443`; en IDS-Suricata, `timeout 20 tcpdump -ni ens5 -c 4 port 443` (la copia de SW-C2).

### A4. Denegación (M2) e instalación de reglas bajo demanda

En Ubuntu-1, `curl -s -m 3 http://10.200.1.10:5432/` (no permitido al alumno). En el log: `M2: AuthorizationDenied`. En SW-A1, `ovs-ofctl -O OpenFlow13 dump-flows br0 table=1 | grep priority=150`: un DROP 150 de 8 s desde la IP de Ubuntu-1 hacia 10.200.1.10:5432 (BD académica). A los 8 s desaparece.

### A5. Monitoreo

| Qué | Dónde y comando |
|---|---|
| Sesiones y switches de cada instancia | VM-CLUSTER: `onos-cli todos tel354:sesiones`, `onos-cli 1 masters` |
| Incidentes y modo de R3 | VM-CLUSTER: `onos-cli 1 tel354:incidentes`, `onos-cli 1 tel354:r3-modo` |
| Contadores por sesión (M3) | VM-CLUSTER: `onos-logs "M3" 5` |
| Alertas del IDS | IDS-Suricata: `tail -f /var/log/suricata/eve.json \| grep '"alert"'` y `journalctl -u ids-adapter -f` |
| Auditoría (M6) | S-IDENTIDAD: `su postgres -c "psql -d campus -c \"SELECT id, ts, evento, sesion_id, detalle->>'usuario' AS usuario FROM auth_log ORDER BY id DESC LIMIT 10\""` |
| Sesiones en la base | S-IDENTIDAD: `su postgres -c "psql -d campus -c \"SELECT s.id, u.uid_ldap, s.switch_dpid, s.puerto, host(s.ip), s.estado FROM sesion s JOIN usuario u ON u.id = s.usuario_id ORDER BY s.id DESC LIMIT 5\""` |
| Leases de Kea | S-SERVICIOS: `curl -s -X POST -H "Content-Type: application/json" -d '{"command":"lease4-get-all","service":["dhcp4"]}' http://10.200.0.13:8000/ \| jq -r '.[0].arguments.leases[] \| .["ip-address"] + " " + .["hw-address"]'` |
| Reglas por switch | VM-CLUSTER: `onos-cli 1 "flows -s any of:0000000000000001"` |

*Tabla A2. Dónde mirar el estado del piloto.*

### A6. Cierre de sesión

En Ubuntu-1, `bash r1-identidad/host/logout.sh` (con la opción A, `logout.sh ens4`). Resultado esperado: las reglas 525, 520, 505, 200 y 190 de la sesión desaparecen de SW-A1 y la sesión queda CERRADA.

## Anexo B. Después de reiniciar una VM

Lo que no es persistente se vuelve a aplicar; lo demás (servicios habilitados, contenedores con `--restart unless-stopped`, la configuración de OVS) se recupera solo.

| VM reiniciada | En la VM (`root@…:~/tel354-campus-sdn#`) |
|---|---|
| VM-CLUSTER | `bash comun/cluster/cluster.sh inband` (los contenedores vuelven solos; las interfaces in-band no) |
| Un switch | `bash comun/topo/slice/ovs_switch.sh <SW>`; en SW-A1 o SW-A2 con túneles, además `tunel_vxlan.sh <SW>` |
| Un servidor o el IDS | `bash comun/topo/slice/red_servidor.sh <nombre> <interfaz>`; en S-RECURSOS y S-CURSOS, el `systemd-run` de la Fase 5 |
| Un host con túnel | `bash comun/topo/slice/tunel_vxlan.sh host <N>` |

*Tabla B1. Qué volver a ejecutar. `ens3` no se toca en ningún caso.*

**Cuando se habilite EAPOL (opción A).** En SW-A1 y SW-A2, `bash comun/topo/slice/tunel_vxlan.sh SW-A1 --borrar` (o `SW-A2`) devuelve `ens5` y `ens6` al bridge con sus números de puerto; en cada host, `bash comun/topo/slice/tunel_vxlan.sh host <N> --borrar` deja `ens4` sin IPv4 hasta el login. M7 instala las reglas 800 y los meters de los puertos sin intervención.

## Anexo C. Fuera del alcance de esta guía

La salida a Internet por SW-C1 (E6) recibe el tráfico por defecto con copia al IDS, pero el NAT y el firewall del borde (R5) no se configuran aquí: los hosts no navegan hacia Internet. M6 sigue fuera de ONOS (servicio en VM-CLUSTER) hasta que el grupo decida lo contrario.
