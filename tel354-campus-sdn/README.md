# tel354-campus-sdn · Prototipo de la red de campus SDN (v10.5)

Código del prototipo del Grupo 01 (TEL354, PUCP 2026-2): una red de campus Zero Trust con ONOS 2.7.0 como controlador, Open vSwitch con OpenFlow 1.3 como plano de datos y los servicios de identidad (FreeRADIUS, OpenLDAP, PostgreSQL y Kea). Ningún equipo tiene red hasta autenticarse con 802.1X; luego solo alcanza lo que permiten su rol y sus cursos, y su comportamiento se vigila para detectar y contener ataques internos.

Los módulos son **apps propias de ONOS** (bundles OSGi en Java 11) que usan solo la API pública del controlador: no se modifica ONOS.

## Contenido

| Directorio | Qué contiene | README |
|---|---|---|
| `comun/` | Lo que usan todos los requerimientos: API común, régimen base (M7 + M8), clúster, configuración, base de datos y topología | [comun](comun/README.md) |
| `r1-identidad/` | R1: M1 (802.1X, sesión, relay DHCP), FreeRADIUS, OpenLDAP, Kea y el cliente del host | [r1-identidad](r1-identidad/README.md) |
| `r2-autorizacion/` | R2: M2 (matriz rol × recurso en la Tabla 1 y denegación) | [r2-autorizacion](r2-autorizacion/README.md) |
| `r3-ataques-encubiertos/` | R3: M3, M4a, M5, M6 (auditoría) e IDS | [r3-ataques-encubiertos](r3-ataques-encubiertos/README.md) |
| `r4-ddos/` | R4 (v10.6.1): M4b detecta la tasa hacia cada servidor y limita a los orígenes (regla 120) o el agregado (350) | [r4](r4-ddos/README.md) |
| `r5-perimetral/` | R5 (v10.5): salida a Internet con NAT en sw-c1, bloqueo de IP (M8) y de dominios (DNS), firmas del IDS y listas actualizables | [r5](r5-perimetral/README.md) |
| `scripts/` | Certificados, pruebas unitarias y servicios de prueba (DNS y recursos) | [scripts](scripts/README.md) |
| `docs/` | Guías de despliegue y de pruebas, y registro de cambios | [docs](docs/README.md) |

| Módulo | App de ONOS | Dónde | Función |
|---|---|---|---|
| — | `tel354.api` | `comun/tel354-api` | Servicios, eventos, cookies y constantes del pipeline |
| M7 + M8 | `tel354.base` | `comun/onos-app-base` | Régimen base de cada switch y caminos fijos del core |
| M1 | `tel354.m1` | `r1-identidad/onos-app-m1` | 802.1X, sesiones, relay DHCP y proxy ARP |
| M2 | `tel354.m2` | `r2-autorizacion/onos-app-m2` | Tabla 1 (permisos por rol) y denegación (DROP 150) |
| M3 | `tel354.m3` | `r3-ataques-encubiertos/onos-app-m3` | Contadores de las reglas vigiladas |
| M4a | `tel354.m4a` | `r3-ataques-encubiertos/onos-app-m4a` | Ventanas deslizantes y alertas del IDS |
| M5 | `tel354.m5` | `r3-ataques-encubiertos/onos-app-m5` | Contención N0–N3, REST y consola de TI |
| M4b | `tel354.m4b` | `r4-ddos/onos-app-m4b` | R4: tasa hacia los servidores, límites 120 y 350 con meters |
| M6 | servicio Python | `r3-ataques-encubiertos/m6-auditoria` | Auditoría en `auth_log` |

## Entorno

El prototipo se despliega en el **slice del VNRT** (14 VMs). Todos los scripts toman sus direcciones de `comun/config/slice.env` y `comun/config/topologia_slice.json`.

| VM | Función | Datos |
|---|---|---|
| vm-cluster | 3 ONOS + 3 Atomix (Docker), M6 | in-band 172.16.0.10 (host), .11–.13 (onos-1..3) |
| sw-c1, sw-c2 | Cores (sw-c1 es además el bastión SSH y, desde la v10.5, el borde a Internet) | LOCAL 172.16.0.21 y .22 |
| sw-a1, sw-a2 | Acceso de los pabellones 1 y 2 | LOCAL 172.16.0.23 y .24 |
| s-identidad | FreeRADIUS, OpenLDAP, PostgreSQL | 10.200.3.10, .11, .12 |
| s-servicios | Kea DHCP, DNS, gestión TI | 10.200.0.13, .14, .5 |
| s-recursos, s-cursos | Recursos del campus y de los cursos | 10.200.1.10 y 10.200.2.10 |
| ids-suricata | Suricata y su adaptador hacia M4a | 10.200.0.20 |
| ubuntu-1, kali-1, ubuntu-2, kali-2 | Usuarios (las Kali hacen de atacante interno) | IP por login |

La gestión va por una red fuera de banda (192.168.100.0/24) a través del bastión sw-c1; ningún script toca la interfaz de gestión (`ens3`, `eth0` en las Kali).

## Manual breve de despliegue

Todo se ejecuta como root (`sudo -i`) desde `/root/tel354-campus-sdn` de cada VM. La guía completa, con los resultados esperados de cada paso, es [`docs/DESPLIEGUE_LAB6.md`](docs/DESPLIEGUE_LAB6.md).

**1. Repositorio y paquetes.** Copiar esta carpeta a `/root/tel354-campus-sdn` en las 14 VMs (desde el bastión, con `scp`), desactivar `unattended-upgrades` e instalar los paquetes de cada VM (Tabla 2 de la guía): Docker, OpenJDK 11 y Maven en vm-cluster; `openvswitch-switch` en los switches; PostgreSQL, slapd y FreeRADIUS en s-identidad; Kea y BIND en s-servicios; Suricata en ids-suricata; `wpasupplicant` e `isc-dhcp-client` en los hosts.

**2. Switches.** Descubrir qué interfaz va a cada enlace con `comun/topo/slice/mapear_enlaces.py` (corrige `topologia_slice.json`) y crear el bridge de cada switch (también fija el techo de Packet-In):

```bash
bash comun/topo/slice/ovs_switch.sh SW-A1      # en cada switch: SW-A1, SW-A2, SW-C1 o SW-C2
```

**3. Red de los servidores.** En s-servicios, s-identidad, s-recursos, s-cursos e ids-suricata:

```bash
bash comun/topo/slice/red_servidor.sh S-IDENTIDAD ens4     # nombre de la VM e interfaz de datos
```

**4. Identidad (s-identidad).**

```bash
bash scripts/gen_certs.sh
python3 comun/db/gen_usuarios.py
bash comun/db/setup_db.sh
bash r1-identidad/servicios/ldap/setup_ldap.sh
bash r1-identidad/servicios/radius/setup_radius.sh
systemctl enable --now freeradius
```

Copiar `/etc/tel354/certs/ca.pem` a la misma ruta en vm-cluster y en los cuatro hosts.

**5. DNS y recursos.** En s-servicios, `bash scripts/servicios/setup_dns.sh`. En s-recursos y s-cursos:

```bash
systemd-run --unit tel354-recursos -p WorkingDirectory=$PWD python3 -u scripts/servicios/recursos.py --json comun/config/recursos_slice.json
```

**6. Clúster y apps (vm-cluster).**

```bash
export JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64
for d in comun/tel354-api comun/onos-app-base r1-identidad/onos-app-m1 r2-autorizacion/onos-app-m2 \
         r3-ataques-encubiertos/onos-app-m3 r3-ataques-encubiertos/onos-app-m4a r3-ataques-encubiertos/onos-app-m5; do
  (cd $d && mvn -q clean install -DskipTests -Dcheckstyle.skip) && echo "OK $d"
done
bash comun/cluster/cluster.sh crear          # 3 Atomix + 3 ONOS e interfaces in-band
bash comun/cluster/cluster.sh maestria       # maestría por región (pabellón y core)
bash comun/cluster/cluster.sh vigia          # servicio que restablece una instancia al reiniciarse
python3 comun/config/fijar_mac.py --ver      # MAC de los servidores: "Faltan: ninguna"
bash comun/tel354-api/instalar_api.sh --sin-compilar
bash comun/onos-app-base/instalar_base.sh --sin-compilar
bash r1-identidad/onos-app-m1/instalar_m1.sh --sin-compilar
bash r3-ataques-encubiertos/instalar_r3.sh --sin-compilar m2 m3 m4a m5
```

El orden importa: `api → base → m1 → m2 → m3 → m4a → m5` (cada app declara las que necesita).

**7. Kea (s-servicios),** cuando el plano in-band ya alcanza PostgreSQL: `bash r1-identidad/servicios/kea/setup_kea.sh ens4`.

**8. Auditoría e IDS.** En vm-cluster, `bash r3-ataques-encubiertos/m6-auditoria/instalar_m6.sh`; en ids-suricata, `bash r3-ataques-encubiertos/ids/instalar_ids.sh`.

**9. Hosts.** Dejar la interfaz de datos sin IP (`ip addr flush dev ens4 scope global`). En las Kali, declarar la gestión con `echo eth0 > /etc/tel354/if_gestion` y usar `eth1`.

**10. Borde de R5 (v10.5).** En sw-c1, `bash r5-perimetral/borde_sw_c1.sh` (puerto interno `wan0` y NAT; antes de instalar `tel354.base` o después, da igual). En ids-suricata, `bash r5-perimetral/ids/cargar_r5.sh`; en s-servicios, `bash r5-perimetral/dns/rpz.sh`. Para actualizar las listas, en sw-c1: `python3 r5-perimetral/actualizar_listas.py`. Detalle y pruebas: [`docs/GUIA_R5_BORDE_v10.5.md`](docs/GUIA_R5_BORDE_v10.5.md).

### Comprobación

| Dónde | Comando | Esperado |
|---|---|---|
| vm-cluster | `bash comun/cluster/cluster.sh estado` | 3 nodos READY y 4 switches disponibles |
| vm-cluster | `onos-cli 1 "apps -a -s"` | `tel354.api`, `base`, `m1`, `m2`, `m3`, `m4a` y `m5` ACTIVE |
| vm-cluster | `onos-cli todos tel354:base` | Acceso: 7/7 reglas y 2/2 meters; SW-C2 33 reglas y SW-C1 32 + 1 + 2L (35 con la lista de prueba de R5) |
| sw-c1 | `bash r5-perimetral/borde_sw_c1.sh --estado` | `wan0` en el puerto 4 y las reglas 190, 195 y 220 |
| sw-a1 | `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep -c cookie` | 30 entradas sin sesiones |
| s-identidad, s-servicios | `systemctl is-active postgresql slapd freeradius` / `kea-dhcp4-server named` | `active` |

## Uso

En un host (cuentas de prueba: `alumno01`…`alumno20`, `docente01`…, `jp01`…, `ti01`…, con la clave `<Rol>2026!`, por ejemplo `Alumno2026!`):

```bash
bash r1-identidad/host/login.sh ens4          # eth1 en las Kali; pide usuario y clave
curl -s http://10.200.1.10:443/               # Campus Virtual: permitido a casi todos los roles
ping -c 2 1.1.1.1                             # R5: Internet, solo con sesión
python3 r5-perimetral/pruebas/pruebas_r5.py   # R5: salida, bloqueo de IP y de dominios
bash r1-identidad/host/logout.sh ens4
```

| Qué ver | Dónde y comando |
|---|---|
| Sesiones | vm-cluster: `onos-cli todos tel354:sesiones` |
| Log de los módulos | vm-cluster: `onos-logs "M1\|M2\|M4a\|M5" 20` |
| Reglas de un switch | sw-a1: `ovs-ofctl -O OpenFlow13 dump-flows br0 --no-stats` |
| Incidentes y modo de R3 | vm-cluster: `onos-cli 1 tel354:incidentes`, `onos-cli 1 tel354:r3-modo` |
| Auditoría | s-identidad: consulta a `auth_log` ([m6-auditoria](r3-ataques-encubiertos/m6-auditoria/README.md)) |

## Pruebas

- **Unitarias (sin ONOS ni slice):** `bash scripts/probar_unitarias.sh` (M1, M2, M5, tel354.base, M6 y adaptador del IDS) y `bash comun/onos-app-base/banco/banco.sh` (régimen base contra un ONOS simulado).
- **Funcionales en el slice:** los casos R1-01 a R3-06 del plan de pruebas se ejecutan con `login.sh`, `curl`, `nmap`, `r3-ataques-encubiertos/pruebas/ataque.py` y las consolas indicadas arriba. El plan, las fichas de cada caso y los resultados están en la Parte IV del informe final; los procedimientos detallados, en [`docs/GUIA_LAB6.md`](docs/GUIA_LAB6.md).

## Tras reiniciar una VM

| VM | Qué volver a ejecutar |
|---|---|
| vm-cluster | Nada si `tel354-vigia` está activo; si no, `cluster.sh inband` y `cluster.sh maestria` |
| Un switch | `bash comun/topo/slice/ovs_switch.sh <SW>` |
| Un servidor o el IDS | `bash comun/topo/slice/red_servidor.sh <VM> <interfaz>`; en s-recursos y s-cursos, el `systemd-run` del paso 5 |

## Antecedente: maqueta de Mininet

La primera versión se desarrolló en Mininet con ONOS 1.13 (`comun/config/demo.env`, `comun/topo/campus_topo_demo.py`, `docs/MANUAL_GENERAL.md`). Se conserva como referencia; la versión vigente es la del slice.
