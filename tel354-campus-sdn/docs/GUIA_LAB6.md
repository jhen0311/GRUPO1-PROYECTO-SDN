# Guía de despliegue y validación del piloto en el slice del LAB6

**TEL354 · PUCP 2026-2 · Grupo 01 · Versión 2.0 · 13/11/2026**

Esta guía despliega y valida la solución completa en la topología propuesta para el LAB6: un clúster de tres instancias de ONOS 2.7 con control in-band, dos switches core (SW-C1 y SW-C2), dos switches de acceso (SW-A1 y SW-A2), cuatro VMs de servidores, una VM con el IDS y cuatro hosts. Tiene el mismo nivel de detalle que la guía del LAB5 (`docs/GUIA_LAB5.md`), que queda como referencia de la topología anterior. Quien solo necesite dejar el piloto funcionando, sin pruebas, puede seguir la guía breve (`docs/DESPLIEGUE_LAB6.md`): los pasos son los mismos.

Se validan todos los módulos: `tel354-api`, M7 y M8 (`tel354.base`, ahora con dos cores), M1, M2, M3, M4a, M5, M6 (fuera de ONOS) y el IDS (Suricata en su propia VM). Además, lo que el LAB5 no permitía: el clúster (reparto de switches entre instancias y continuidad si cae una) y el control in-band.

**Capturas.** Cada paso indica qué captura tomar (G01 a G60) para el informe de validación. Que se vean el prompt y el comando.

**Versión del código.** `tel354-campus-sdn-vX.zip` es el zip de la versión que se valida: reemplazar `vX` por la del archivo recibido (por ejemplo, `v7`). El paso 2 deja la carpeta anterior como `tel354-campus-sdn.anterior`, para que no se mezclen archivos de versiones previas.

**Cómo leer los comandos.** Antes de cada bloque se indica la VM y el prompt; el nombre de la VM en el prompt puede ser otro en tu slice. Los bloques contienen solo comandos y van sin `sudo`: en cada VM se entra con el usuario de la imagen y se pasa a root con `sudo -i`. En PowerShell, un comando por línea. En la consola de ONOS el prompt es `onos@root >`.

**ens3 no se toca.** `ens3` es la interfaz de gestión de cada VM (SSH desde el gateway). Ningún script del proyecto la limpia, la configura, la agrega a un bridge ni hace 802.1X o DHCP sobre ella: `ovs_switch.sh`, `red_servidor.sh`, `cluster.sh`, `instalar_ids.sh`, `tunel_vxlan.sh`, `login.sh`, `logout.sh` y `wpa_accion.sh` la rechazan si se les pasa. En una VM cuya interfaz de gestión tenga otro nombre (por ejemplo, `eth0` en una Kali), se declara en `/etc/tel354/if_gestion` (paso 17).

## 1. Topología del piloto

### 1.1. VMs

| VM | Función | Interfaces de datos (además de ens3) | IP de datos | Puerto en el gateway |
|---|---|---|---|---|
| VM-CLUSTER | 3 ONOS 2.7 + 3 Atomix 3.1 (Docker), M6 | ens4 → SW-C1 (E4), ens5 → SW-C2 (E5) | 172.16.0.10 (host); onos-1 .11 y onos-2 .12 por ens4, onos-3 .13 por ens5 | `<P_CLUSTER>` |
| SW-C1 | Core 1, `of:00000000000000c1` | ens4–ens8 | LOCAL 172.16.0.21 | `<P_SWC1>` |
| SW-C2 | Core 2, `of:00000000000000c2` | ens4–ens12 | LOCAL 172.16.0.22 | `<P_SWC2>` |
| SW-A1 | Acceso del pabellón 1, `of:0000000000000001` | ens4–ens6 | LOCAL 172.16.0.23 | `<P_SWA1>` |
| SW-A2 | Acceso del pabellón 2, `of:0000000000000002` | ens4–ens6 | LOCAL 172.16.0.24 | `<P_SWA2>` |
| S-SERVICIOS | Kea DHCP 2.4 + Control Agent, DNS (BIND), gestión TI (SSH) | ens4 | 10.200.0.5, .13, .14 | `<P_SSERV>` |
| S-IDENTIDAD | FreeRADIUS 3.2, OpenLDAP, PostgreSQL 16 | ens4 | 10.200.3.10, .11, .12 | `<P_SIDEN>` |
| S-RECURSOS | Campus Virtual, Biblioteca, BD académica y administrativa | ens4 | 10.200.1.10, .20, .30, .40 | `<P_SRECU>` |
| S-CURSOS | Lab SDN TEL354, Nube TEL141, Curso 3 | ens4 | 10.200.2.10, .20, .30 | `<P_SCURS>` |
| IDS-Suricata | Suricata (pasivo) + adaptador hacia M4a | ens4 (E17, espejo de SW-C1), ens5 (E11, espejo de SW-C2), ens6 (E12, alertas) | 10.200.0.20 en ens6 | `<P_IDS>` |
| Ubuntu-1 | Usuario del pabellón 1 (alumno01) | ens4 → SW-A1 | La da el login | `<P_U1>` |
| Kali-1 | Atacante del pabellón 1 (alumno02) | ens4 → SW-A1 | La da el login | `<P_K1>` |
| Ubuntu-2 | Usuario del pabellón 2 (docente01) | ens4 → SW-A2 | La da el login | `<P_U2>` |
| Kali-2 | Usuario y atacante del pabellón 2 (jp01) | ens4 → SW-A2 | La da el login | `<P_K2>` |

*Tabla 1. VMs del piloto. La última columna se llena con los puertos del gateway del slice: a cada VM se entra con `ssh -p <puerto> ubuntu@<IP_GATEWAY>`.*

### 1.2. Puertos OpenFlow

| Switch | Puerto OF (interfaz) → destino |
|---|---|
| SW-C1 | 1 (ens4) → SW-A1 · 2 (ens5) → SW-C2 · 3 (ens6) → VM-CLUSTER · 4 (ens7) → Internet · 5 (ens8) → IDS (espejo) |
| SW-C2 | 1 (ens4) → SW-A2 · 2 (ens5) → SW-C1 · 3 (ens6) → VM-CLUSTER · 4 → S-SERVICIOS · 5 → S-IDENTIDAD · 6 → S-RECURSOS · 7 → S-CURSOS · 8 (ens11) → IDS (espejo) · 9 (ens12) → IDS (alertas) |
| SW-A1 | 1 (ens4) → SW-C1 · 2 (ens5) → Ubuntu-1 · 3 (ens6) → Kali-1 |
| SW-A2 | 1 (ens4) → SW-C2 · 2 (ens5) → Ubuntu-2 · 3 (ens6) → Kali-2 |

*Tabla 2. Puertos fijos (`ofport_request`), tomados de `comun/config/topologia_slice.json`. Si en un switch las interfaces tienen otro nombre (`ip -br link`), se corrige la columna `nic` de ese archivo antes del paso 4.*

### 1.3. Qué cambia respecto al LAB5

| Aspecto | LAB5 (`GUIA_LAB5.md`) | LAB6 (esta guía) |
|---|---|---|
| Control | 1 instancia de ONOS, fuera de banda por la red de gestión | 3 instancias en clúster (Atomix), in-band por 172.16.0.0/16: el tráfico OpenFlow usa los enlaces de datos |
| Perfil | `TEL354_ENV=una_instancia.env` | `slice.env`, el perfil por defecto (no se exporta nada) |
| Core | Un switch (sw1) | SW-C1 y SW-C2 unidos por E3; M8 programa los dos (`"cores"` en la network config de `tel354.base`) |
| Servidores | Coubicados en controller (13 IP en ens4) | Cuatro VMs; SW-C2 reescribe la MAC de destino de cada servidor (no hay router) |
| IDS | Suricata en controller, sobre ens4 | VM propia con dos espejos (E17 del borde, E11 de los servidores) y una interfaz de alertas (E12) |
| Régimen base | 7 + 7 + 20 reglas | 7 + 7 + 38 + 38 reglas |
| Inventario | Ansible del LAB5 | Sin inventario: a cada VM se entra por su puerto del gateway |

*Tabla 3. Diferencias con el LAB5.*

### 1.4. Plano de control in-band

Cada switch tiene una IP en su interfaz LOCAL (172.16.0.21 a .24) y se conecta a las tres instancias (172.16.0.11 a .13, puerto 6653). OVS deja pasar ese tráfico con sus reglas ocultas de in-band, antes que cualquier regla de OpenFlow, así que los switches se conectan aunque todavía no haya reglas. Todo lo demás que usa el plano de control (RADIUS, PostgreSQL, Kea, la REST de M4a) va por las reglas de M8: las instancias y el host de VM-CLUSTER tienen la ruta a 10.200.0.0/16 por un gateway virtual (172.16.0.1, MAC fija `02:00:00:00:00:c8`), y los cores entregan cada 172.16.0.1x/32 con su MAC en el core del que cuelga y lo mandan por E3 en el otro. Las reglas de estos destinos no dependen de la base de datos: M8 las instala en cuanto ve los cores, y recién entonces ONOS alcanza PostgreSQL para leer `switch_acceso`.

## 2. Preparación

### Paso 1. Copiar el zip a cada VM

En la terminal de tu equipo (PowerShell), desde la carpeta del zip, ejecutar (una línea por VM; cada una pide la contraseña):

```powershell
scp -P <P_CLUSTER> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SWC1> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SWC2> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SWA1> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SWA2> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SSERV> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SIDEN> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SRECU> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_SCURS> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_IDS> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_U1> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_K1> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_U2> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
scp -P <P_K2> tel354-campus-sdn-vX.zip ubuntu@<IP_GATEWAY>:
```

En las VM Kali se usa su usuario (por ejemplo, `kali@<IP_GATEWAY>`). Conviene abrir una pestaña de terminal por VM con `ssh -p <puerto> ubuntu@<IP_GATEWAY>`.

### Paso 2. Preparación común (las 14 VMs)

En `ubuntu@<VM>:~$` ejecutar:

```bash
sudo -i
```

En `root@<VM>:~#` ejecutar:

```bash
cd /root
rm -rf tel354-campus-sdn.anterior; [ -d tel354-campus-sdn ] && mv tel354-campus-sdn tel354-campus-sdn.anterior
python3 -m zipfile -e /home/$SUDO_USER/tel354-campus-sdn-vX.zip /root/
systemctl disable --now unattended-upgrades apt-daily.timer apt-daily-upgrade.timer 2>/dev/null; true
cd /root/tel354-campus-sdn && ip -br addr
```

`python3 -m zipfile` descomprime sin depender de `unzip`. Las actualizaciones automáticas se desactivan porque, al terminar, reinician `systemd-networkd`, que reaplica netplan sobre las interfaces de datos y deshace lo que configuran los scripts (en el LAB5 deshizo los túneles una madrugada). `ens3` no cambia.

Resultado esperado: `ens3` con su IP de gestión y las interfaces de datos de la Tabla 1.

**Captura G01:** `ip -br addr` de VM-CLUSTER, SW-C2 e IDS-Suricata.

### Paso 3. Paquetes

En `root@<VM>:~/tel354-campus-sdn#` ejecutar `apt update` y la línea que corresponde a la VM:

| VM | Comando |
|---|---|
| VM-CLUSTER | `DEBIAN_FRONTEND=noninteractive apt install -y docker.io openjdk-11-jdk maven jq sshpass python3-requests python3-psycopg2 postgresql-client` |
| SW-C1, SW-C2, SW-A1, SW-A2 | `DEBIAN_FRONTEND=noninteractive apt install -y openvswitch-switch tcpdump` |
| S-IDENTIDAD | `DEBIAN_FRONTEND=noninteractive apt install -y postgresql postgresql-client slapd ldap-utils freeradius freeradius-ldap freeradius-postgresql kea-admin openssl` |
| S-SERVICIOS | `DEBIAN_FRONTEND=noninteractive apt install -y kea-dhcp4-server kea-ctrl-agent bind9 dnsutils curl jq` |
| S-RECURSOS, S-CURSOS | `DEBIAN_FRONTEND=noninteractive apt install -y tcpdump` |
| IDS-Suricata | `DEBIAN_FRONTEND=noninteractive apt install -y suricata jq tcpdump` |
| Ubuntu-1, Ubuntu-2 | `DEBIAN_FRONTEND=noninteractive apt install -y wpasupplicant isc-dhcp-client nmap dnsutils netcat-openbsd curl tcpdump` |
| Kali-1, Kali-2 | `DEBIAN_FRONTEND=noninteractive apt install -y wpasupplicant isc-dhcp-client nmap hping3 dsniff dnsutils netcat-openbsd curl tcpdump python3-scapy` |

*Tabla 4. Paquetes por VM. `kea-admin` va en S-IDENTIDAD porque ahí se crea la base de leases; `sshpass` deja usar la consola de las tres instancias con un solo comando (`onos-cli`).*

En S-IDENTIDAD y S-SERVICIOS ejecutar además `systemctl stop freeradius kea-dhcp4-server kea-ctrl-agent 2>/dev/null; true`: arrancan con su configuración de fábrica y se configuran en los pasos 7 y 13.

## 3. Plano de datos

### Paso 4. Switches

`ovs_switch.sh` crea `br0` con el datapath-id del switch, OpenFlow 1.3 y `fail_mode=secure` (sin controlador no reenvía nada), agrega cada interfaz de datos con su número de puerto fijo, le da a LOCAL su IP 172.16.0.2x/16 y apunta el switch a las tres instancias. Toma todo de `topologia_slice.json` y `slice.env`.

En `root@SW-C1:~/tel354-campus-sdn#` ejecutar:

```bash
bash comun/topo/slice/ovs_switch.sh SW-C1
```

Igual en SW-C2, SW-A1 y SW-A2, con su nombre.

Resultado esperado: los puertos con los números de la Tabla 2 (por ejemplo, `1(ens4): …` a `9(ens12): …` en SW-C2) y los tres controladores con `is_connected: false`: el clúster aún no existe.

**Captura G02:** la salida en SW-C2 y en SW-A1.

### Paso 5. ¿Pasa EAPOL por los enlaces de los hosts?

En el LAB5 la red virtual del slice descartaba las tramas a las direcciones reservadas 01:80:c2:00:00:0x, entre ellas las de 802.1X (01:80:c2:00:00:03), y los hosts llegaban a su switch por túneles VXLAN. Antes de seguir se comprueba si el slice del LAB6 las reenvía: con la opción A no hacen falta túneles.

En `root@SW-A1:~#` ejecutar:

```bash
timeout 30 tcpdump -eni ens5 -c 3 ether proto 0x888e
```

Mientras corre, en `root@Ubuntu-1:~#` ejecutar (envía tres EAPOL-Start por `ens4`, sin instalar nada):

```bash
python3 -c "import socket,time; s=socket.socket(socket.AF_PACKET,socket.SOCK_RAW); s.bind(('ens4',0)); m=bytes.fromhex(open('/sys/class/net/ens4/address').read().strip().replace(':','')); [s.send(bytes.fromhex('0180c2000003')+m+bytes.fromhex('888e01010000')+bytes(46)) or time.sleep(1) for _ in range(3)]"
```

| Resultado en SW-A1 | Qué significa | Qué hacer |
|---|---|---|
| `3 packets captured`, `EAPOL start` | El slice reenvía 802.1X | **Opción A**: los hosts hacen login directamente por `ens4` (paso 18) |
| `0 packets captured` | El slice descarta 802.1X | Túneles VXLAN host ↔ switch (paso 18) |

*Tabla 5. Decisión sobre los túneles. Conviene repetirlo en SW-A2 con Ubuntu-2: los enlaces pueden comportarse distinto.*

**Captura G03:** el `tcpdump` de SW-A1.

## 4. Servidores

### Paso 6. Red de datos de los servidores y del IDS

En el core no hay router: los servidores mandan todo lo que no es de su /24 al gateway virtual 10.200.x.1 con la MAC fija `02:00:00:00:00:c8` (ARP estático), y SW-C2 reescribe la MAC de destino de lo que va a cada servidor. Por eso las reglas de M8 necesitan la MAC de cada servidor, que `red_servidor.sh` imprime.

En `root@S-SERVICIOS:~/tel354-campus-sdn#` ejecutar:

```bash
bash comun/topo/slice/red_servidor.sh S-SERVICIOS ens4
```

Igual en S-IDENTIDAD (`S-IDENTIDAD ens4`), S-RECURSOS (`S-RECURSOS ens4`), S-CURSOS (`S-CURSOS ens4`) e IDS-Suricata (`IDS-Suricata ens6`: solo la interfaz de alertas lleva IP; las de espejo quedan sin IP).

Resultado esperado: `S-SERVICIOS: 10.200.0.5 10.200.0.13 10.200.0.14 en ens4; 10.0.0.0/8 y 172.16.0.0/16 por 10.200.0.1 (02:00:00:00:00:c8)` y la línea `MAC de ens4 para topologia_slice.json: fa:16:3e:…`. **Anotar las cinco MAC**: se cargan en el paso 11.

**Captura G04:** la salida en las cinco VMs.

### Paso 7. S-IDENTIDAD: certificados, base de datos, LDAP y RADIUS

En `root@S-IDENTIDAD:~/tel354-campus-sdn#` ejecutar:

```bash
bash scripts/gen_certs.sh
python3 comun/db/gen_usuarios.py
bash comun/db/setup_db.sh
bash r1-identidad/servicios/ldap/setup_ldap.sh
bash r1-identidad/servicios/radius/setup_radius.sh
systemctl enable freeradius && systemctl restart freeradius
install -m 644 -o $SUDO_USER /etc/tel354/certs/ca.pem /home/$SUDO_USER/ca.pem
```

`gen_certs.sh` crea la CA de la demo y los certificados de FreeRADIUS (EAP-TTLS), OpenLDAP (LDAPS) y PostgreSQL (TLS) en `/etc/tel354/certs`. `setup_db.sh` crea las bases `campus` (modelo, roles de cada módulo, semilla, usuarios del piloto y el disparador de M6) y `kea` (leases), hace escuchar a PostgreSQL en 10.200.3.12 y solo acepta a sus clientes: las instancias y el host de VM-CLUSTER (172.16.0.0/24, con TLS), Kea (10.200.0.0/24) y FreeRADIUS. FreeRADIUS se reinicia al final porque necesita la base `campus` para arrancar. La última línea deja `ca.pem` en el home del usuario para copiarlo.

En `root@S-IDENTIDAD:~/tel354-campus-sdn#` ejecutar para comprobar:

```bash
systemctl is-active postgresql slapd freeradius | paste -d' ' <(printf "%s\n" postgresql slapd freeradius) -
su postgres -c "psql -d campus -Atc \"SELECT split_part(campus_rol_efectivo(uid_ldap),'|',1), count(*) FROM usuario GROUP BY 1 ORDER BY 1\""
su postgres -c "psql -d campus -Atc \"SELECT dpid, pabellon FROM switch_acceso ORDER BY pabellon\""
ss -lntup | grep -E ":1812|:636|:5432"
```

Resultado esperado: los tres servicios `active`; 20 cuentas o más por rol (REJECT 1 es `inactivo.demo`, desactivada a propósito); `of:0000000000000001|1` y `of:0000000000000002|2`; FreeRADIUS en 1812, LDAPS en 636 y PostgreSQL en `10.200.3.12:5432`.

**Captura G05:** la salida de la comprobación.

### Paso 8. Distribuir ca.pem

VM-CLUSTER lo necesita para que ONOS (JDBC con `verify-ca`) y M6 validen a PostgreSQL; los hosts, para que el supplicant valide a FreeRADIUS (EAP-TTLS con `domain_suffix_match`). Como las VMs no se ven entre sí por la red de gestión, se pasa por tu equipo.

En PowerShell ejecutar:

```powershell
scp -P <P_SIDEN> ubuntu@<IP_GATEWAY>:ca.pem .
scp -P <P_CLUSTER> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_U1> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_K1> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_U2> ca.pem ubuntu@<IP_GATEWAY>:
scp -P <P_K2> ca.pem ubuntu@<IP_GATEWAY>:
```

En VM-CLUSTER y en los cuatro hosts, en `root@<VM>:~/tel354-campus-sdn#`, ejecutar:

```bash
mkdir -p /etc/tel354/certs && install -m 644 /home/$SUDO_USER/ca.pem /etc/tel354/certs/ca.pem
openssl x509 -in /etc/tel354/certs/ca.pem -noout -subject
```

Resultado esperado: `subject=C = PE, O = PUCP TEL354 G01, CN = TEL354 Demo CA`.

### Paso 9. S-SERVICIOS: DNS

En `root@S-SERVICIOS:~/tel354-campus-sdn#` ejecutar:

```bash
bash scripts/servicios/setup_dns.sh
```

`setup_dns.sh` configura BIND con la zona `campus.pucp.edu.pe`, escuchando solo en 10.200.0.14 y 127.0.0.1 y respondiendo solo a la intranet (10.0.0.0/8). Es lo mismo que el paso 8 de la guía del LAB5, en un script.

Resultado esperado: `named: active · paideia -> 10.200.1.10`. Kea se configura en el paso 13, cuando el fabric ya une S-SERVICIOS con PostgreSQL.

### Paso 10. S-RECURSOS y S-CURSOS: recursos de prueba

`recursos.py` levanta un servicio TCP por cada recurso de `recursos_slice.json` (HTTP 200 con su nombre en los puertos web, una línea en los demás). Cada VM levanta los de sus IP y omite los de la otra.

En `root@S-RECURSOS:~/tel354-campus-sdn#` ejecutar (y lo mismo en S-CURSOS):

```bash
systemd-run --unit tel354-recursos -p WorkingDirectory=$PWD python3 -u scripts/servicios/recursos.py --json comun/config/recursos_slice.json
sleep 2; journalctl -u tel354-recursos --no-pager | grep -E "\[ok\]|activos"
```

Resultado esperado: en S-RECURSOS, `[ok]` para 10.200.1.10:443, 10.200.1.20:443, 10.200.1.30:5432 y 10.200.1.40:5432; en S-CURSOS, para 10.200.2.10:8181, 10.200.2.20:443 y 10.200.2.30:8000. Los recursos en el puerto 22 los atiende el `sshd` de la VM (sale como `[error] … Address already in use`, y es correcto).

**Captura G06:** la salida en las dos VMs.

## 5. Plano de control

### Paso 11. VM-CLUSTER: compilación y MAC de los servidores

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
export JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64
for d in comun/tel354-api comun/onos-app-base r1-identidad/onos-app-m1 r2-autorizacion/onos-app-m2 \
         r3-ataques-encubiertos/onos-app-m3 r3-ataques-encubiertos/onos-app-m4a r3-ataques-encubiertos/onos-app-m5; do
  (cd $d && mvn -q -U clean install -DskipTests -Dcheckstyle.skip > /root/mvn-${d##*/}.log 2>&1) && echo "OK $d" || echo "FALLA $d (/root/mvn-${d##*/}.log)"
done
ls */*/target/*.oar comun/*/target/*.oar 2>/dev/null | wc -l
bash comun/onos-app-base/banco/banco.sh | tail -1
```

Resultado esperado: siete `OK`, siete `.oar` y `52 verificaciones … todas las verificaciones pasan` (el banco de `tel354.base` incluye el escenario E16, con los dos cores del piloto). `tel354-api` va primero porque las demás apps la toman de `~/.m2`. `-Dcheckstyle.skip` es necesario: el pom padre de ONOS 2.7 exige javadoc completo en cada método.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar con las MAC del paso 6:

```bash
python3 comun/config/fijar_mac.py S-SERVICIOS <MAC>
python3 comun/config/fijar_mac.py S-IDENTIDAD <MAC>
python3 comun/config/fijar_mac.py S-RECURSOS <MAC>
python3 comun/config/fijar_mac.py S-CURSOS <MAC>
python3 comun/config/fijar_mac.py IDS-Suricata <MAC>
python3 comun/config/fijar_mac.py --ver
```

Resultado esperado: las cinco MAC y `Faltan: ninguna`. `fijar_mac.py` solo cambia el valor `mac` de cada servidor en `topologia_slice.json`; la MAC del host de VM-CLUSTER (172.16.0.10) se lee de `ens4` al generar la network config.

**Captura G07:** la compilación, el banco y `fijar_mac.py --ver`.

### Paso 12. Clúster

`cluster.sh crear` genera la configuración de Atomix y ONOS (`gen_cluster.py`), levanta los seis contenedores en la red Docker 192.168.200.0/24 (que no sale al slice) y conecta cada instancia al plano in-band con una interfaz macvlan de IP y MAC fijas: onos-1 y onos-2 sobre `ens4` (hacia SW-C1), onos-3 sobre `ens5` (hacia SW-C2). También le da al host la IP 172.16.0.10 en `ens4` y copia `onos-cli` y `onos-logs` a `/usr/local/bin`.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
grep -E "^IF_SWC" comun/config/slice.env; ip -br link | grep -vE "lo|docker|veth|br-"
bash comun/cluster/cluster.sh crear
until curl -sf -u onos:rocks http://192.168.200.11:8181/onos/v1/applications >/dev/null; do sleep 10; done; sleep 60
bash comun/cluster/cluster.sh estado
```

Si las interfaces hacia SW-C1 y SW-C2 no son `ens4` y `ens5`, corregir antes `IF_SWC1` e `IF_SWC2` en `comun/config/slice.env` (por ejemplo, `sed -i 's/^IF_SWC2=.*/IF_SWC2=ens6/' comun/config/slice.env`). `cluster.sh` rechaza `ens3`.

Resultado esperado: los seis contenedores `Up`; los tres nodos `READY`; los cuatro switches `disponible`, con su `managementAddress` 172.16.0.2x. La primera vez Docker descarga las imágenes de ONOS y Atomix (unos minutos).

En `root@SW-C2:~#` ejecutar:

```bash
ovs-vsctl --columns=target,is_connected,role list controller
```

Resultado esperado: tres controladores `is_connected: true`, uno `master` y dos `slave`.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
onos-cli 1 nodes
onos-cli 1 masters
onos-cli 1 links
```

Resultado esperado: tres nodos `READY`; los cuatro switches repartidos entre las instancias; seis enlaces (SW-A1↔SW-C1, SW-C1↔SW-C2 y SW-C2↔SW-A2, en ambos sentidos). Si salen como `INDIRECT`, ONOS los descubrió por BDDP porque la red virtual no reenvía LLDP (01:80:c2:00:00:0e): no afecta.

`onos-cli` abre la consola de Karaf de una instancia por la red Docker (`onos-cli 3` para onos-3; `onos-cli todos <comando>` lo ejecuta en las tres). Las apps del proyecto atienden los switches de los que su instancia es master, así que los comandos `tel354:*` muestran lo de esa instancia: se ejecutan con `todos`. `onos-logs "<patrón>" [minutos]` filtra el log de las tres instancias juntas (`onos-logs -f "<patrón>"` en vivo).

**Captura G08:** `cluster.sh estado`, el `list controller` de SW-C2, `nodes` y `masters`.

### Paso 13. Apps de ONOS y Kea

Orden: `api → base → m1 → m2 → m3 → m4a → m5` (ONOS lo impone con `onos.app.requires`). Cada instalador carga la network config de su app, generada del perfil, y la instala en el clúster por la REST de onos-1 (una vez para las tres instancias).

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
bash comun/tel354-api/instalar_api.sh --sin-compilar
bash comun/onos-app-base/instalar_base.sh --sin-compilar
sleep 20; ping -c 3 10.200.3.12
```

Resultado esperado: `tel354.api` y `tel354.base` en `ACTIVE | versión 2.0.0`, y el `ping` a PostgreSQL responde. Ese ping prueba el plano in-band entero: sale del host (172.16.0.10) por SW-C1 (regla 200 de 10.200.3.12/32 → E3), entra a SW-C2 (200 a 10.200.3.12/32 → MAC de S-IDENTIDAD, puerto 5) y vuelve por la regla 200 de 172.16.0.10/32 de cada core.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
bash r1-identidad/onos-app-m1/instalar_m1.sh --sin-compilar
bash r3-ataques-encubiertos/instalar_r3.sh --sin-compilar m2 m3 m4a m5
onos-cli 1 "apps -a -s" | grep tel354
onos-cli todos tel354:base
```

Resultado esperado: las siete apps ACTIVE y, entre las tres instancias, los cuatro switches:

| switch | rol | uplink | hosts | reglas | meters |
|---|---|---|---|---|---|
| of:0000000000000001 | acceso 1 | 1 | [2,3] | 7/7 | 2/2 |
| of:0000000000000002 | acceso 2 | 1 | [2,3] | 7/7 | 2/2 |
| of:00000000000000c1 | core | - | [] | 38/38 | - |
| of:00000000000000c2 | core | - | [] | 38/38 | - |

*Tabla 6. Régimen base del piloto. Cada core tiene 9 reglas por cada uno de los 2 pabellones (los dos: las del que cuelga del otro core salen por E3), 18 destinos fijos (13 IP de servidores, la del IDS y las 4 del plano de control: en SW-C2 con su MAC y su puerto, en SW-C1 hacia E3 salvo los nodos que cuelgan de él), la salida por defecto y el drop. SW-C1 recibe los /32 de los servidores y no un 10.200.0.0/16: con un /16, un paquete a una 10.200.x.y inexistente rebotaría sin fin entre los cores (SW-C2 lo devolvería por su salida por defecto).*

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar para ver los logs de la instalación:

```bash
onos-logs "M1:|M2:|M4a|M5:|M7|M8|ERROR|Exception" 15 | tail -40
```

Resultado esperado: `M8: core of:00000000000000c1 … salida por defecto 4` y lo mismo para c2; una línea `régimen base completo` por switch (en la instancia master de cada uno); `M1: autenticador 802.1X listo (NAS /172.16.0.1x … -> RADIUS 10.200.3.10:1812)` y `M1: relay DHCP listo` en cada instancia, con su propia IP in-band; `M4a iniciado: W1 = 10 s, W2 = 600 s`; `M5: modo ACTIVO`. Sin `ClassNotFoundException` ni `Unresolved constraint`.

Con el fabric en marcha, en `root@S-SERVICIOS:~/tel354-campus-sdn#` ejecutar:

```bash
ping -c 3 10.200.3.12
bash r1-identidad/servicios/kea/setup_kea.sh ens4
curl -s -X POST -H "Content-Type: application/json" -d '{"command":"version-get","service":["dhcp4"]}' http://10.200.0.13:8000/ | jq -r '.[0].result'
```

Resultado esperado: el `ping` responde (de S-SERVICIOS a S-IDENTIDAD, ambos en SW-C2: el paquete entra por el puerto 4 y sale por el 5 con la MAC reescrita); `kea-dhcp4 active` y `kea-ctrl-agent active`; y `0`. `setup_kea.sh` arma `kea-dhcp4.conf` con los pools por rol y pabellón (`gen_kea_conf.py`), los leases en PostgreSQL y los tres relays de M1 (172.16.0.11 a .13); Kea se configura después del fabric porque Kea 2.4 no arranca si no alcanza su base de leases.

**Captura G09:** la instalación de las apps y `tel354:base`. **G10:** el log filtrado. **G11:** Kea.

## 6. Auditoría e IDS

### Paso 14. M6 en VM-CLUSTER

M6 es, por ahora, un servicio Python en el host de VM-CLUSTER, fuera de ONOS: lee el log de onos-1, onos-2 y onos-3 y la REST de M5, y escribe en `auth_log` con el rol `onos_m6` (solo INSERT; el disparador de `06_m6.sql` completa `usuario_id` y `dispositivo_id`). Llega a PostgreSQL desde 172.16.0.10 por el plano in-band.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
bash r3-ataques-encubiertos/m6-auditoria/instalar_m6.sh
journalctl -u m6-auditoria -n 5 --no-pager
```

Resultado esperado: `Ran 14 tests … OK`, `creada /etc/tel354/m6.env para el perfil slice.env`, `conexión OK` y el servicio `active (running)`; en el journal, la lectura de `onos-1`, `onos-2` y `onos-3`.

### Paso 15. IDS-Suricata

Suricata escucha en modo pasivo las dos copias que mandan los cores: `ens4` recibe la del borde (SW-C1, puerto 5: lo que sale a Internet) y `ens5` la de los servidores (SW-C2, puerto 8: lo que entra a cada servidor). Cada interfaz tiene su propia entrada `af-packet` con su `cluster-id`. El adaptador lee `eve.json` y manda cada alerta a la REST de M4a (`/onos/campus-ids/v1/alertas`) por `ens6` (10.200.0.20): primero a onos-3 (172.16.0.13, que cuelga de SW-C2) y, si no responde, a onos-1 y onos-2.

En `root@IDS-Suricata:~/tel354-campus-sdn#` ejecutar:

```bash
bash r3-ataques-encubiertos/ids/instalar_ids.sh
curl -s -u onos:rocks -X POST -H "Content-Type: application/json" http://172.16.0.13:8181/onos/campus-ids/v1/alertas \
  -d '{"src_ip":"10.99.0.1","dst_ip":"10.200.1.10","proto":"tcp","dst_port":443,"sid":1000004,"categoria":"Web Application Attack","firma":"prueba"}'; echo
```

Resultado esperado: `Configuration provided was successfully loaded`; `suricata` e `ids-adapter` en `active (running)`; `Interfaces: ens4 ens5 · Reglas: 3 · Destino: http://172.16.0.13:8181/…`; y la REST de M4a responde `{"resultado":"SIN_SESION"}` (la IP 10.99.0.1 no tiene sesión: la alerta se descarta sin efectos). Esa respuesta prueba el camino de las alertas: IDS → SW-C2 (puerto 9) → regla 200 de 172.16.0.13/32 → onos-3.

**Captura G12:** M6 e IDS.

## 7. Hosts

### Paso 16. Certificado y paquetes

Ya se hizo en los pasos 3 y 8. En `root@Ubuntu-1:~/tel354-campus-sdn#` (y en Kali-1, Ubuntu-2 y Kali-2) ejecutar para comprobar:

```bash
ls /etc/tel354/certs/ca.pem && ip -br addr
```

### Paso 17. Interfaz de gestión en las Kali

Si en una VM la interfaz de gestión no es `ens3` (en Kali puede ser `eth0`), se declara antes de hacer login o montar túneles. Por ejemplo, en `root@Kali-1:~#` ejecutar:

```bash
echo eth0 > /etc/tel354/if_gestion
```

Con eso, `login.sh`, `logout.sh`, `wpa_accion.sh`, el hook de dhclient y `tunel_vxlan.sh` tratan a `eth0` como intocable, y la interfaz de datos es la otra (en los comandos de abajo, reemplazar `ens4` por ella).

### Paso 18. Enlace de datos: opción A o túneles

**Opción A** (EAPOL pasa, paso 5). En cada host ejecutar:

```bash
ip addr flush dev ens4 scope global; ip link set ens4 up
```

El login se hace con `login.sh ens4`: la IP de usuario queda en `ens4`.

**Túneles VXLAN** (EAPOL no pasa). Cada host llega a su switch de acceso por un túnel sobre su enlace de datos: el host manda sus tramas por `vx-swa1` (pabellón 1) o `vx-swa2` (pabellón 2), y el switch las recibe por el puerto `vx-hN` de su bridge, con el mismo número OpenFlow que tenía la interfaz física. Las tramas 802.1X viajan intactas dentro del túnel.

| Par | Host | Switch | Interfaz del switch | IP switch / host | VNI | Puerto OF | Interfaz del host |
|---|---|---|---|---|---|---|---|
| 1 | Ubuntu-1 | SW-A1 | ens5 | 172.31.21.2 / .1 | 1001 | 2 (vx-h1) | vx-swa1 |
| 2 | Kali-1 | SW-A1 | ens6 | 172.31.22.2 / .1 | 1002 | 3 (vx-h2) | vx-swa1 |
| 3 | Ubuntu-2 | SW-A2 | ens5 | 172.31.23.2 / .1 | 1003 | 2 (vx-h3) | vx-swa2 |
| 4 | Kali-2 | SW-A2 | ens6 | 172.31.24.2 / .1 | 1004 | 3 (vx-h4) | vx-swa2 |

*Tabla 7. Túneles VXLAN del piloto (los mismos de la guía del LAB5, con los puertos del LAB6).*

Primero el lado de los switches. En `root@SW-A1:~/tel354-campus-sdn#` ejecutar (y en SW-A2, con `SW-A2`):

```bash
bash comun/topo/slice/tunel_vxlan.sh SW-A1
```

Luego cada host con su número de par. En `root@Ubuntu-1:~/tel354-campus-sdn#` ejecutar (Kali-1: `host 2`; Ubuntu-2: `host 3`; Kali-2: `host 4`):

```bash
bash comun/topo/slice/tunel_vxlan.sh host 1
```

Resultado esperado: en el switch, los puertos de `br0` son `ens4` y los dos `vx-h*` (no `ens5` ni `ens6`); en el host, `vx-swa1 listo: ens4 172.31.21.1/30 responde el switch`. En VM-CLUSTER, `onos-cli todos tel354:base` sigue mostrando hosts [2,3] con 7/7 y 2/2.

Los túneles **no son persistentes**: se vuelven a montar tras reiniciar una VM o si `systemd-networkd` reaplica netplan (sección 15). Mientras haya túneles, no ejecutar `netplan apply` ni `networkctl reconfigure` sobre las interfaces de datos.

**Captura G13:** la salida en SW-A1 y en Ubuntu-1.

Con esto el piloto queda desplegado. La Tabla 4 de la guía breve resume el estado esperado de cada VM.

## 8. Pruebas del plano de control y del régimen base

Ventanas recomendadas para todas las pruebas: VM-CLUSTER con `onos-logs -f "M1|M2|M4a|M5|M7|M8"`; el host de la prueba; el switch de acceso del host; y una consola de ONOS (`onos-cli 1`). Antes de cada prueba, `date` en el host para cruzar los tiempos con el log (las VMs están en UTC; Lima = UTC−5).

| Prueba | Qué verifica | Paso | Captura |
|---|---|---|---|
| C1 | Clúster: tres nodos, switches repartidos, conexión in-band a las tres instancias | 19 | G14 |
| C2 | Régimen de dos cores: reglas por prioridad, tránsito por E3 y espejos al IDS | 20 | G15, G16 |
| C3 | Plano in-band: servicios del controlador por las reglas de M8 | 21 | G17 |

*Tabla 8. Pruebas del clúster y de M7/M8 con dos cores. La continuidad ante la caída de una instancia se prueba con una sesión activa (V9, sección 9).*

### Paso 19. Clúster (C1)

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
onos-cli 1 nodes
onos-cli 1 masters
onos-cli 1 "roles"
```

En `root@SW-A1:~#` ejecutar:

```bash
ovs-vsctl --columns=target,is_connected,role list controller
ovs-appctl bridge/dump-flows br0 | grep -cE "priority=18[0-9]{4}"
```

Resultado esperado: tres nodos `READY`; cada switch con un master y dos respaldos (`roles`); en SW-A1, las tres sesiones OpenFlow `is_connected: true` (una `master`) y las reglas ocultas de in-band de OVS (prioridades de 180000 en adelante, invisibles para `dump-flows`): son las que dejan pasar el OpenFlow por los enlaces de datos sin depender de las reglas de M8. Desde la v10.3 la maestría la fija `bash comun/cluster/cluster.sh maestria` (regiones por pabellón y core; ver `docs/CAMBIOS_V10.md`): onos-1 con SW-C1, onos-2 con SW-A1 y onos-3 con SW-A2 y SW-C2. Con el servicio `tel354-vigia` activo (`cluster.sh vigia`), no hace falta `balance-masters` ni `device-role`.

**Captura G14:** `masters`, `roles` y la salida de SW-A1.

### Paso 20. Régimen de dos cores (C2)

En `root@SW-C1:~#` y en `root@SW-C2:~#` ejecutar:

```bash
ovs-ofctl -O OpenFlow13 dump-flows br0 --no-stats | grep -oE "priority=[0-9]+" | sort | uniq -c
ovs-ofctl -O OpenFlow13 dump-flows br0 --no-stats | grep -E "dl_vlan=10[12]|priority=190"
```

| Prioridad | SW-C1 | SW-C2 | Qué hace |
|---|---|---|---|
| 210 | 4 | 4 | Tránsito etiquetado: VLAN 101/102 y VLAN 999 por pabellón |
| 205 | 2 | 2 | Retorno a Cuarentena (push VLAN 999) |
| 200 | 30 | 30 | Retorno a usuarios por rol y pabellón (12) + destinos fijos (18) |
| 190 | 1 | 1 | Resto de IPv4: SW-C1 → Internet (4) + IDS (5); SW-C2 → SW-C1 (2) |
| 0 | 1 | 1 | Drop |
| **Total** | **38** | **38** | |

*Tabla 9. Reglas de M8 en los cores.*

Resultado esperado en la segunda línea: en SW-C1, `dl_vlan=101 → output:1` (pabellón propio) y `dl_vlan=102 → output:2` (el pabellón 2 cuelga de SW-C2: sale por E3); en SW-C2, al revés (`dl_vlan=102 → output:1`, `dl_vlan=101 → output:2`). La 190 de SW-C1 termina en `output:4,output:5`.

En `root@SW-C2:~#` ejecutar para ver los destinos fijos:

```bash
ovs-ofctl -O OpenFlow13 dump-flows br0 --no-stats | grep -E "priority=200,ip,nw_dst=(10\.200|172\.16)"
```

Resultado esperado: una regla por IP de servidor con `set_field:<MAC del servidor>->eth_dst,output:<puerto>,output:8` (la copia al IDS por E11), salvo 10.200.0.20 (el IDS no se copia a sí mismo); 172.16.0.13 con la MAC de onos-3 por el puerto 3; y 172.16.0.10 a .12 por el puerto 2 (hacia SW-C1, donde se entregan con su MAC).

**Captura G15:** el conteo en los dos cores. **G16:** los destinos fijos de SW-C2.

### Paso 21. Plano in-band (C3)

Cada instancia de ONOS habla con FreeRADIUS, PostgreSQL y Kea desde su IP in-band. Se prueba desde el espacio de red de cada contenedor (con las herramientas del host, `nsenter`), porque la imagen de ONOS no trae `ping`.

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
for n in 1 2 3; do
  p=$(docker inspect -f '{{.State.Pid}}' onos-$n)
  echo "onos-$n: $(nsenter -t $p -n ip -br addr show inband)"
  nsenter -t $p -n ping -c 2 -W 1 10.200.3.12 | tail -1
done
PGPASSWORD=m7-demo psql "host=10.200.3.12 dbname=campus user=onos_m7 sslmode=verify-ca sslrootcert=/etc/tel354/certs/ca.pem" -Atc "SELECT count(*) FROM switch_acceso"
```

Resultado esperado: onos-1 172.16.0.11, onos-2 .12 y onos-3 .13, las tres con `0% packet loss` hacia PostgreSQL; y `2` desde el host (172.16.0.10) con TLS verificado. onos-1 y onos-2 cruzan SW-C1 y E3; onos-3 entra directo a SW-C2.

**Captura G17:** la salida.

## 9. Pruebas de M1

Correspondencia de usuarios: Ubuntu-1 alumno01 / `Alumno2026!`, Kali-1 alumno02 / `Alumno2026!`, Ubuntu-2 docente01 / `Docente2026!`, Kali-2 jp01 / `Jp2026!`. `<IF>` es la interfaz de la sesión: con túnel, `vx-swa1` en el pabellón 1 y `vx-swa2` en el 2; con la opción A, `ens4`. En una consola, `onos-cli todos "log:set DEBUG pe.edu.pucp.tel354.m1"` una vez.

| # | Host y comando | Resultado esperado |
|---|---|---|
| V1 | Ubuntu-1: `ping -c 2 -W 1 10.200.1.10` | Sin IP y sin respuesta |
| V2 | Ubuntu-1: `bash r1-identidad/host/login.sh <IF>` (alumno01) y `curl -s http://10.200.1.10:443/` | IP 10.17.x.y/12, gateway 10.16.0.1; responde `Campus Virtual (HTTPS)`. En el log de la instancia master de SW-A1: EAPOL-Start, Access-Accept, AUTENTICADA, DHCPDISCOVER, ACTIVA |
| V3 | SW-A1: `ovs-ofctl -O OpenFlow13 dump-flows br0 --no-stats \| grep -E "priority=(525\|520\|505\|200\|190\|110)"` | Las reglas de la sesión; 525 y 505 con `meter:` (el de la 800 de su puerto) |
| V4 | Ubuntu-2: login (docente01); Kali-2: login (jp01) | 10.50.x.y y 10.34.x.y; en SW-C2, su tráfico a los servidores no cruza E3 (pabellón y servidores cuelgan de SW-C2) |
| V5 | Kali-1: login (alumno02) y `nmap -sn -n 10.17.0.0/24` | `0 hosts up`; ArpProbe en el log |
| V6 | Kali-1: `hping3 -S -a 10.17.0.77 -p 443 -c 3 10.200.1.10` y `timeout 5 arpspoof -i <IF> 10.16.0.1` | BindingViolation (IP) y BindingViolation (ARP) inequívoca |
| V7 | ONOS (instancia master de SW-A1): `tel354:sesiones` y `tel354:sesion-revocar <id de Kali-1>` | El puerto de Kali-1 baja 5 s; EAP-Request/Identity; Kali-1 se reautentica sola |
| V8 | SW-A1: `ovs-ofctl -O OpenFlow13 mod-port br0 2 down; sleep 3; ovs-ofctl -O OpenFlow13 mod-port br0 2 up` | Sesión de Ubuntu-1 cerrada con DESCONEXION |
| V8' | Ubuntu-1: `SIN_DHCP=1 bash r1-identidad/host/login.sh <IF>` | A los 60 s, `sin DHCP en 60 s` y cierre con DESCONEXION |
| V9 | Paso 22: cae la instancia master de SW-A1 con la sesión de Ubuntu-1 activa | El tráfico sigue; otra instancia toma SW-A1; la sesión se conserva y el logout funciona |
| V10 | Ubuntu-1: `bash r1-identidad/host/logout.sh <IF>` | Reglas retiradas y sesión CERRADA |

*Tabla 10. Pruebas de M1 en el piloto. La instancia master de cada switch la da `onos-cli 1 masters`; ahí se ejecutan los comandos de sesión (`onos-cli <n> tel354:sesiones`).*

**Capturas G18 a G27:** una por prueba (V1 = G18 … V8' = G25, V10 = G27), con el host y el log lado a lado.

En `root@S-IDENTIDAD:~#` ejecutar para ver las sesiones en la base:

```bash
su postgres -c "psql -d campus -c \"SELECT s.id, u.uid_ldap, s.switch_dpid, s.puerto, host(s.ip), s.vlan_id, s.estado, s.motivo_cierre FROM sesion s JOIN usuario u ON u.id = s.usuario_id ORDER BY s.id DESC LIMIT 10\""
```

### Paso 22. Caída de una instancia con una sesión activa (V9)

Es la prueba que el LAB5 no permitía. Con Ubuntu-1 en sesión (V2), se detiene la instancia master de SW-A1 mientras Ubuntu-1 hace peticiones. Las reglas están en el switch (con `fail_mode=secure` no se borran al perder un controlador) y en el almacén distribuido de ONOS, y la sesión está en PostgreSQL: otra instancia toma el switch y nada se reinstala.

En `root@Ubuntu-1:~/tel354-campus-sdn#` ejecutar y dejar corriendo (unos 60 s):

```bash
for i in $(seq 120); do curl -s -m 1 -o /dev/null -w "%{http_code} " http://10.200.1.10:443/; sleep 0.5; done; echo
```

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar (reemplazar `N` por el número de la instancia master de SW-A1, según `onos-cli 1 masters`):

```bash
date +%T; docker stop onos-N
sleep 15; onos-cli 1 masters; onos-cli 2 masters
```

(si `N` es 1, consultar con `onos-cli 2` y `onos-cli 3`). Cuando termine el bucle, en `root@Ubuntu-1:~/tel354-campus-sdn#` ejecutar `bash r1-identidad/host/logout.sh <IF>`. Luego, en VM-CLUSTER, devolver la instancia:

```bash
docker start onos-N; sleep 90
onos-cli 1 nodes; onos-cli 1 masters
```

Resultado esperado: todas las respuestas `200` (a lo sumo una o dos en `000` durante el cambio de master); SW-A1 pasa a otra instancia en menos de 10 s (sondas de inactividad de 5 s); en el log de la nueva master, la conciliación de M7 no envía Flow-Mods (`régimen base completo` sin `+N -M`); el logout cierra la sesión desde la nueva instancia; al volver, el vigía (`tel354-vigia`) le devuelve su interfaz in-band (Docker la pierde al detener el contenedor), reaplica la maestría con el nodo `READY` y la app `mlb` le devuelve sus switches en unos 35 s. Sin el vigía: `bash comun/cluster/cluster.sh inband onos-N` y luego `bash comun/cluster/cluster.sh maestria`.

**Captura G26:** el bucle en Ubuntu-1, `masters` antes y después, y el log de la nueva master.

## 10. Pruebas de M2

M2 instala la Tabla 1 en cada switch de acceso al detectarlo (el que tiene la regla 600 de M7), la recalcula con `policy_changed` y atiende el slow-path de la regla 55 con un DROP 150 de 8 s y `AuthorizationDenied`. Antes de empezar, cerrar sesión en los cuatro hosts.

| Prueba | Qué verifica | Paso | Captura |
|---|---|---|---|
| M2-1, M2-2 | Tabla 1 completa en los dos switches de acceso | 23 | G28 |
| M2-3, M2-4 | Permiso y denegación con DROP 150 | 24 | G29 |
| M2-5 | `policy_changed` sin correr scripts | 25 | G30 |
| M2-7, M2-8 | Cierre de sesión e idempotencia al reiniciar | 26 | G31 |

*Tabla 11. Pruebas de M2.*

### Paso 23. Tabla 1 (M2-1, M2-2)

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
onos-cli todos tel354:m2
onos-logs "M2:" 60 | grep -E "Tabla 1 completa|salida 50"
```

En `root@SW-A1:~#` (y en SW-A2) ejecutar:

```bash
ovs-ofctl -O OpenFlow13 dump-flows br0 table=1 --no-stats | grep -oE "priority=[0-9]+" | sort | uniq -c
```

Resultado esperado: `Matriz: 13 permisos por rol` y `LISTEN policy_changed: conectado` en cada instancia; cada switch de acceso con `21/21` en la instancia que es su master; en el switch, 13 reglas 100 y 60, 58 ×2, 57, 55 ×2, 50 y 0 (21). Si aparece `salida 50 en espera de las reglas 55 y 57`, es la falla cerrada: la 50 entra en la pasada siguiente.

**Captura G28.**

### Paso 24. Permiso y denegación (M2-3, M2-4)

En Ubuntu-1, login (alumno01) y luego:

```bash
curl -s -o /dev/null -w "%{http_code}\n" http://10.200.1.10:443/
curl -m 3 http://10.200.1.30:5432/; echo "salida $?"
```

En `root@SW-A1:~#`, dentro de los 8 s siguientes, ejecutar:

```bash
ovs-ofctl -O OpenFlow13 dump-flows br0 table=1 | grep priority=150
```

Resultado esperado: el Campus Virtual responde `200`; la BD académica no responde; una regla 150 con `hard_timeout=8` para `10.17.x.y → 10.200.1.30 tcp 5432`, y en el log `M2: AuthorizationDenied sesion N [alumno01 ALUMNO] -> 10.200.1.30 proto 6 puerto 5432`. El paquete denegado nunca sale de SW-A1: no llega a los cores ni al IDS.

**Captura G29.**

### Paso 25. policy_changed (M2-5)

En `root@S-IDENTIDAD:~#` ejecutar:

```bash
su postgres -c "psql -d campus -c 'INSERT INTO permiso_rol VALUES (1, 8)'"
```

En VM-CLUSTER, `sleep 3; onos-logs "M2:" 1`. Luego, en S-IDENTIDAD:

```bash
su postgres -c "psql -d campus -c 'DELETE FROM permiso_rol WHERE rol_id = 1 AND recurso_id = 8'"
```

y en VM-CLUSTER, otra vez `sleep 3; onos-logs "M2:" 1`.

Resultado esperado: tras el INSERT, `M2: policy_changed (1 avisos, tablas [permiso_rol])`, `matriz actualizada: 15 permisos` y `Tabla 1: +2 -0` en cada switch de acceso (Alumno y JP, por herencia), cada uno en su instancia master; tras el DELETE, `13 permisos` y `+0 -2`. El aviso llega a las tres instancias por `LISTEN/NOTIFY` de PostgreSQL, por el plano in-band.

**Captura G30.**

### Paso 26. Cierre e idempotencia (M2-7, M2-8)

En Ubuntu-1 repetir el `curl` a la 5432 y, antes de 8 s, `bash r1-identidad/host/logout.sh <IF>`. Luego, en `root@VM-CLUSTER:~/tel354-campus-sdn#`:

```bash
onos-cli todos "bundle:restart pe.edu.pucp.tel354.tel354-m2"
sleep 15; onos-logs "M2:" 1
```

Resultado esperado: `M2: sesión N cerrada: 1 reglas de M2 retiradas`; tras el reinicio, `Tabla 1 completa` por switch sin líneas `Tabla 1: +… -…` ni meters nuevos.

**Captura G31.**

## 11. Pruebas de M5 y M3

Se siguen las pruebas P1 a P11 de la Guía de M5 (Sección 6), con los hosts del piloto: Kali-1 (alumno02, SW-A1), Kali-2 (jp01, SW-A2), Ubuntu-1 (alumno01) y Ubuntu-2 (docente01). M5 aplica la contención desde la instancia master del switch del origen: los comandos `tel354:r3-simular` se ejecutan en esa instancia (`onos-cli <n>`), con el id de la sesión que da `tel354:sesiones`.

Antes, en `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar para que N2 venza en dos minutos:

```bash
sed 's/"n2Seg": 3600/"n2Seg": 120/' r3-ataques-encubiertos/config/r3-netcfg.json > /tmp/r3-prueba.json
curl -s -u onos:rocks -X POST -H "Content-Type: application/json" http://192.168.200.11:8181/onos/v1/network/configuration -d @/tmp/r3-prueba.json
```

| # | Comando en la instancia master (`onos-cli <n>`) | Dónde mirar |
|---|---|---|
| P1 | `tel354:r3-simular --destino "10.200.1.30:tcp:21,22,23,25,80,110,135,139,443,445" <Kali-1> P` | SW-A1: regla 300 hacia 10.200.1.30 (900 s); `tel354:reserva` = 1 |
| P2 | `tel354:r3-simular --destino "10.200.1.30:tcp:5432" <Kali-1> N` | SW-A1: 302, 301 ×2 y 300 con `meter:`; `ovs-ofctl -O OpenFlow13 dump-meters br0`; en Kali-1, el DNS responde y el Campus Virtual no |
| P3 | `tel354:r3-simular-contador <incidente P2>` | `renovado por 120 s` |
| P4 | Kali-1: `logout.sh <IF>` y `login.sh <IF>` | Las 4 reglas con la IP nueva |
| P5 | Esperar 120 s | `venció sin renovación`; reserva en 0 |
| P6 | VM-CLUSTER: `curl -s -u onos:rocks -X POST -H "Content-Type: application/json" http://192.168.200.11:8181/onos/campus/v1/incidentes/<P2>/confirmar -d '{"minutos": 10, "motivo": "validación P6"}'` | Kali-1 pasa a 10.113.x.y (VLAN 999); solo DNS. La respuesta del DNS usa la 205 de SW-C2 (push VLAN 999 → E3) y la 210 de VLAN 999 de SW-C1 (→ SW-A1) |
| P7 | `tel354:r3-simular --destino 10.200.0.5 --destino 10.200.0.13 … (8 destinos) <Kali-2> D` y `tel354:incidente-descartar <P7> --motivo "validación"` | SW-A2: N2 y luego sin reglas |
| P8 | Cargar `/tmp/r3-prueba.json` con `"reservaPorSwitch": 2` y `tel354:r3-simular … <Ubuntu-1> D` | `reserva insuficiente`, incidente en N0 con `reserva_llena` |
| P9, P10 | `tel354:r3-simular --destino "10.34.0.77" <Kali-2> SUPLANTACION` y `tel354:r3-simular --destino "10.32.0.1" --inequivoca <Kali-2> SUPLANTACION` | N2 + PRIORITARIA; luego confirmación automática y Kali-2 en 10.114.x.y |
| P11 | `tel354:r3-modo OBSERVACION`, `tel354:r3-simular --destino "10.200.3.12:tcp:22,80,443,1812,5432,636,8000,8181,3306,25" <Ubuntu-2> P`, `tel354:r3-modo ACTIVO` | Incidente en N0 con nivel calculado N1; sin reglas en SW-A2 |

*Tabla 12. Pruebas de M5 en el piloto. Karaf 4.2 quiere las opciones antes de los argumentos y el destino entre comillas.*

**Capturas G32 a G39:** P1 = G32, P2 = G33, P3 y P5 = G34, P6 = G35, P7 = G36, P8 = G37, P9 y P10 = G38, P11 = G39.

**Contadores de M3 (convivencia con M7).** Con P2 activa y `ping -i 0.5 10.200.1.10` corriendo en Kali-1, en VM-CLUSTER ejecutar `onos-logs "M3|M5" 2`: `CounterDelta` cada 5 s y `renovado por 120 s`; sin el ping, `venció sin renovación`. En SW-A1, las 300 a 302 de M5 conviven con las 800 de M7, y `onos-cli todos tel354:base` sigue en 7/7 y 2/2. **Captura G40.**

Al terminar, volver a la configuración normal:

```bash
curl -s -u onos:rocks -X POST -H "Content-Type: application/json" http://192.168.200.11:8181/onos/v1/network/configuration -d @r3-ataques-encubiertos/config/r3-netcfg.json
```

Para terminar antes de tiempo las sanciones de P6 y P10, en `root@S-IDENTIDAD:~#` ejecutar y repetir el login del host:

```bash
su postgres -c "psql -d campus -c \"UPDATE cuarentena SET inicio = now() - interval '2 min', fin = now() - interval '1 min' WHERE fin > now() AND incidente_id IN (SELECT id FROM incidente WHERE fuente = 'SIM')\""
```

### Paso 27. Cadena completa con tráfico real (Scapy)

En `root@Kali-1:~/tel354-campus-sdn#` (alumno02, con la sesión ACTIVA) ejecutar:

```bash
python3 r3-ataques-encubiertos/pruebas/ataque.py puertos --destino 10.200.1.30 --puertos 20-35 --tasa 2
python3 r3-ataques-encubiertos/pruebas/ataque.py red --destinos 10.200.1.31-45 --puerto 22 --tasa 2
python3 r3-ataques-encubiertos/pruebas/ataque.py ip-falsa --destino 10.200.1.10 --ip-falsa 10.17.0.77
```

| Escenario | Umbral que dispara | Resultado esperado |
|---|---|---|
| `puertos` | P1 = 10 en W1 = 10 s | ThreatSuspected (ESCANEO_PUERTOS); contención en SW-A1 |
| `red` | D1 = 8 en W1 = 10 s | ThreatSuspected (ESCANEO_RED) |
| `ip-falsa` | BindingViolation, sin umbral | SUPLANTACION inmediata |

*Tabla 13. Cadena M2 → M4a → M5 con tráfico real. Entre escenarios, descartar el incidente (`tel354:incidente-descartar`) para seguir sin contención.*

**Capturas G41 a G43:** un escenario por captura; se envían también los tres CSV que deja el script (hora de cada envío, para medir el tiempo de detección contra el log).

## 12. Pruebas de M4a y del IDS

| Prueba | Qué verifica | Paso | Captura |
|---|---|---|---|
| A1 | REST de M4a por el plano in-band (paso 15) y umbrales cargados | 28 | G44 |
| A2 | Espejos: el IDS ve el tráfico a los servidores (E11) y el que sale al borde (E17) | 28 | G45 |
| A3 | Escaneo de puertos: M2 → M4a (P) → M5 (N1) | 29 | G46 |
| A4 | Petición maliciosa: Suricata → adaptador → M4a (IDS) → M5 (N2), e `IDS_ALERTA` en `auth_log` | 30 | G47, G48 |
| A5 | Fuerza bruta HTTP: 10 POST en 30 s → M4a → M5 | 31 | G49 |

*Tabla 14. Pruebas de M4a y del IDS. Antes de empezar, cerrar sesión en los cuatro hosts.*

### Paso 28. M4a y espejos (A1, A2)

En `root@VM-CLUSTER:~/tel354-campus-sdn#` ejecutar:

```bash
onos-logs "M4a iniciado|M5: suscrito" 120
```

Resultado esperado: `M4a iniciado: W1 = 10 s, W2 = 600 s` y `M5: suscrito a ThreatSuspected (M4a)` en cada instancia.

Con Ubuntu-1 en sesión (alumno01), en `root@IDS-Suricata:~#` ejecutar:

```bash
timeout 30 tcpdump -ni ens5 -c 4 "tcp port 443"
```

Mientras corre, en Ubuntu-1, `curl -s http://10.200.1.10:443/`. Luego, en `root@IDS-Suricata:~#`, `timeout 30 tcpdump -ni ens4 -c 2 "host 203.0.113.10"` y, mientras corre, en `root@Ubuntu-1:~#`:

```bash
ip route add 203.0.113.10/32 via 10.16.0.1 dev <IF>
curl -s -m 3 http://203.0.113.10/; ip route del 203.0.113.10/32
```

La ruta de prueba hace que esa sola dirección salga por la interfaz de la sesión: la ruta por defecto del host es la de gestión y no se toca.

Resultado esperado: en `ens5`, los paquetes de Ubuntu-1 hacia 10.200.1.10:443 (la copia de SW-C2, solo el sentido hacia el servidor); en `ens4`, el SYN hacia 203.0.113.10 (la Tabla 1 lo deja pasar con la 50, y la regla 190 de SW-C1 lo manda a Internet con copia al IDS). El `curl` no recibe respuesta: el NAT del borde (R5) no está configurado.

**Captura G44:** el log. **G45:** los dos `tcpdump`.

### Paso 29. Escaneo de puertos (A3)

En Ubuntu-1, login (alumno01) y:

```bash
nmap -Pn -sS -p 1-40 --max-rate 20 10.200.1.30
```

En `root@SW-A1:~#` ejecutar `ovs-ofctl -O OpenFlow13 dump-flows br0 table=1 | grep -E "priority=30[0-2]"`, y en VM-CLUSTER `onos-cli todos "tel354:incidentes --abiertos"`.

Resultado esperado: una línea `M2: AuthorizationDenied` por puerto; al décimo puerto distinto, `M4a: ThreatSuspected P=10/10 W=10s sesion N -> [10.200.1.30/6[…]]`; `M5: incidente I [alumno01 ESCANEO_PUERTOS Bajo/MAYOR N1, 1 sesiones]`; en SW-A1, una regla 300 (`drop`) desde la IP de Ubuntu-1 hacia 10.200.1.30 con `hard_timeout=900`. Para seguir sin la contención: `tel354:incidente-descartar I --motivo "prueba A3"` en la instancia master de SW-A1.

**Captura G46.**

### Paso 30. Petición maliciosa (A4)

Con Ubuntu-1 en sesión, en `root@Ubuntu-1:~#` ejecutar:

```bash
curl -s -o /dev/null -w "%{http_code}\n" "http://10.200.1.10:443/buscar?q=1%20UNION%20SELECT%20usuario,clave"
```

En `root@IDS-Suricata:~#` ejecutar:

```bash
grep '"event_type":"alert"' /var/log/suricata/eve.json | tail -1 | jq -c '{sid: .alert.signature_id, firma: .alert.signature, src: .src_ip, dst: .dest_ip, iface: .in_iface}'
journalctl -u ids-adapter -n 3 --no-pager
```

En `root@S-IDENTIDAD:~#`, tras unos segundos:

```bash
su postgres -c "psql -P pager=off -d campus -c \"SELECT id, evento, sesion_id, detalle->>'firma_sid' AS sid, detalle->>'tipo' AS tipo FROM auth_log ORDER BY id DESC LIMIT 5\""
```

Resultado esperado: el Campus Virtual responde `200` (el IDS no bloquea); en `eve.json`, la alerta `1000004` (`TEL354 peticion maliciosa SQLi`) desde la IP de Ubuntu-1 por `ens5`; en el adaptador, `OK 200 {"resultado":"ACEPTADA"} 1000004 10.17.x.y` contra 172.16.0.13; en el log, `M4a: IdsAlert sid 1000004 sev 1 tipo PETICION_MALICIOSA sesion N … sensor servidores-sw-c2`, `M4a: ThreatSuspected IDS=1/1 W=60s …` y `M5: incidente I [alumno01 PETICION_MALICIOSA Fuerte/CRITICO N2 …]`; en `auth_log`, `IDS_ALERTA` (sid 1000004), `SOSPECHA` y `CONTENCION_APLICADA`.

**Captura G47:** Ubuntu-1, `eve.json`, el adaptador y el log. **G48:** `auth_log`.

Al terminar, `tel354:incidente-descartar I --motivo "prueba A4"` en la instancia master de SW-A1.

### Paso 31. Fuerza bruta HTTP (A5)

Con Kali-1 en sesión (alumno02), en `root@Kali-1:~#` ejecutar:

```bash
for i in $(seq 12); do curl -s -o /dev/null -X POST -d "usuario=admin&clave=$i" http://10.200.1.10:443/login; done
```

Resultado esperado: la alerta `1000002` (`TEL354 fuerza bruta HTTP`, a partir del décimo POST en 30 s); `M4a: IdsAlert sid 1000002 … tipo FUERZA_BRUTA_SERVICIO`; y la decisión de M5 para ese tipo. Al terminar, descartar el incidente.

**Captura G49.**

## 13. Pruebas de M6

M6 se instaló en el paso 14. Las pruebas de las secciones 9 a 12 ya dejaron eventos en `auth_log`.

En `root@S-IDENTIDAD:~#` ejecutar:

```bash
su postgres -c "psql -d campus -Atc \"SELECT has_table_privilege('onos_m6','auth_log','INSERT'), has_table_privilege('onos_m6','sesion','SELECT')\""
su postgres -c "psql -P pager=off -d campus -c \"SELECT id, evento, sesion_id, usuario_id, dispositivo_id, detalle->>'usuario' AS usuario FROM auth_log ORDER BY id DESC LIMIT 10\""
```

Resultado esperado: `t|f` (INSERT sí, SELECT no); el ciclo AUTH_ACEPTADA, SESION_AUTENTICADA, SESION_ACTIVA, AUTORIZACION_DENEGADA y SESION_CERRADA, con `usuario_id` y `dispositivo_id` completados por el disparador. Con tres instancias, cada evento aparece una sola vez aunque lo registre la instancia que atendió el switch.

**Captura G50.**

En Ubuntu-1, login y logout. Luego, en `root@VM-CLUSTER:~#`, `systemctl restart m6-auditoria; sleep 5`, y en S-IDENTIDAD:

```bash
su postgres -c "psql -d campus -c \"SELECT ts, evento, count(*) FROM auth_log WHERE ts > now() - interval '10 minutes' GROUP BY ts, evento, detalle::text HAVING count(*) > 1\""
```

Resultado esperado: ninguna fila (el reinicio sigue desde su punto de control).

**Captura G51.**

## 14. Qué enviar si algo falla

| Nivel | Evidencia |
|---|---|
| Compilación | `/root/mvn-<módulo>.log` |
| Clúster | `bash comun/cluster/cluster.sh estado`, `onos-cli 1 nodes`, `docker logs onos-N 2>&1 \| tail -80` |
| Apps | `onos-cli 1 "apps -a -s"`, `onos-cli todos "scr:list" \| grep -i tel354` y `onos-logs "tel354\|Exception" 30 \| tail -60` |
| Plano de datos | El `dump-flows` del switch y el `tel354:base` de las tres instancias |
| Pruebas | La prueba, el resultado obtenido y `onos-logs "M1:\|M2:\|M4a\|M5:\|M7\|M8" 15 \| tail -60`; M6: `journalctl -u m6-auditoria -n 40`; IDS: `journalctl -u suricata -u ids-adapter -n 40` |

*Tabla 15. Evidencias para corregir un fallo.*

## 15. Reinicios y limpieza

Lo que no es persistente se vuelve a aplicar tras reiniciar una VM; los servicios habilitados, los contenedores (`--restart unless-stopped`) y la configuración de OVS se recuperan solos.

| VM reiniciada | En la VM (`root@…:~/tel354-campus-sdn#`) |
|---|---|
| VM-CLUSTER | `bash comun/cluster/cluster.sh inband` (los contenedores vuelven solos; sus interfaces in-band no) |
| Un switch | `bash comun/topo/slice/ovs_switch.sh <SW>`; con túneles, además `bash comun/topo/slice/tunel_vxlan.sh <SW>` |
| Un servidor o el IDS | `bash comun/topo/slice/red_servidor.sh <nombre> <interfaz>`; en S-RECURSOS y S-CURSOS, el `systemd-run` del paso 10 |
| Un host con túnel | `bash comun/topo/slice/tunel_vxlan.sh host <N>` |

*Tabla 16. Qué volver a ejecutar. `ens3` no se toca en ningún caso.*

**Cuando se habilite la opción A.** En SW-A1 y SW-A2, `bash comun/topo/slice/tunel_vxlan.sh <SW> --borrar` devuelve `ens5` y `ens6` al bridge con sus números de puerto; en cada host, `bash comun/topo/slice/tunel_vxlan.sh host <N> --borrar` deja `ens4` sin IPv4 hasta el login, que se hace con `login.sh ens4`. M7 instala las reglas 800 y los meters de los puertos sin intervención.

**Dejar el slice limpio.** En VM-CLUSTER: `systemctl disable --now m6-auditoria; bash comun/cluster/cluster.sh borrar`. En IDS-Suricata: `bash r3-ataques-encubiertos/ids/instalar_ids.sh --desinstalar`. En cada switch: `ovs-vsctl --if-exists del-br br0`. En los servidores: `systemctl disable --now postgresql slapd freeradius kea-dhcp4-server kea-ctrl-agent named 2>/dev/null; systemctl stop tel354-recursos 2>/dev/null`. Las IP de datos desaparecen al reiniciar la VM.
