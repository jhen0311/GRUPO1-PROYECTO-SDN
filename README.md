<div align="center">

# Red de campus SDN · Zero Trust

### Arquitectura de red de campus universitario basada en SDN/OpenFlow, con autenticación 802.1X, control de acceso por rol, detección de ataques internos, mitigación de DDoS y seguridad perimetral

**TEL354 · Redes Definidas por Software**<br>
Pontificia Universidad Católica del Perú · 2026-2 · **Grupo 01**

<br>

[![ONOS](https://img.shields.io/badge/ONOS-2.7.0_(3_instancias)-0B5394?style=for-the-badge)](https://opennetworking.org/onos/)
[![OpenFlow](https://img.shields.io/badge/OpenFlow-1.3-2E7D32?style=for-the-badge)](https://opennetworking.org/)
[![Open vSwitch](https://img.shields.io/badge/Open%20vSwitch-2.17-455A64?style=for-the-badge)](https://www.openvswitch.org/)
[![Java](https://img.shields.io/badge/Java-11-F57C00?style=for-the-badge)](https://openjdk.org/projects/jdk/11/)
[![Versión](https://img.shields.io/badge/versión-v10.6.1-6A1B9A?style=for-the-badge)](tel354-campus-sdn/)

</div>

---

## El problema

En una red de campus tradicional, cualquier equipo conectado a una toma de red recibe conectividad y puede alcanzar los servidores internos: la red **confía por ubicación**. En un campus con miles de usuarios (alumnos, jefes de práctica, docentes, personal administrativo, TI e invitados), ese modelo deja expuestos los recursos académicos y administrativos, y no ve lo que hace un usuario que ya entró.

## La solución

Una red de campus **SDN** con enfoque **Zero Trust**: estar conectado no otorga confianza. Un controlador **ONOS** programa los switches **Open vSwitch** por **OpenFlow 1.3** según la identidad y el rol de cada usuario:

1. **Sin autenticación no hay red.** El puerto de acceso solo deja pasar 802.1X. El usuario se autentica con EAP-TTLS contra FreeRADIUS (clave en OpenLDAP, rol en PostgreSQL); ONOS nunca ve la contraseña.
2. **Cada rol alcanza solo lo suyo.** Con la sesión aceptada, el equipo recibe por DHCP una IP del bloque de su rol, y el switch le aplica la matriz rol × recurso. Lo que no está permitido se descarta en el propio switch.
3. **Lo que hace un usuario autenticado se vigila.** Los intentos denegados, la suplantación de IP o ARP y las alertas del IDS alimentan la detección, que contiene al usuario de forma escalonada: primero bloquea un destino, luego restringe la sesión y solo con confirmación de TI lo pasa a cuarentena.
4. **El volumen hacia un servidor tiene tope.** Si el tráfico hacia un servidor se dispara, el switch de acceso limita al equipo que lo genera; si el ataque viene repartido entre muchos equipos, el core limita el total hacia ese servidor.
5. **El borde con Internet también filtra.** Solo sale a Internet quien tiene sesión; las IP y dominios de listas de reputación se bloquean en el borde y en el DNS, y un equipo que insiste en contactarlos queda contenido en su switch.

| | Requerimiento | Estado |
|:-:|---|---|
| **R1** | Control de acceso de usuarios válidos según su rol | Implementado y validado en el slice |
| **R2** | Restricción de recursos privilegiados a usuarios autorizados | Implementado y validado en el slice |
| **R3** | Detección y mitigación de ataques encubiertos en la intranet | Implementado y validado en el slice |
| **R4** | Detección y mitigación de DDoS de fuerza bruta en la intranet | Implementado y validado en el slice (v10.6.1) |
| **R5** | Seguridad perimetral frente a ataques externos | Implementado y validado en el slice (v10.5) |

## Arquitectura

```
                 VM-CLUSTER: 3 ONOS 2.7.0 + 3 Atomix (Docker) · M6 · control in-band
                        │ 172.16.0.11–.13                     │
                ┌───────┴──────┐                      ┌───────┴──────┐
   Internet ────┤    SW-C1     ├──────────────────────┤    SW-C2     ├── S-IDENTIDAD (FreeRADIUS, OpenLDAP, PostgreSQL)
  (NAT, R5)     │  core 1,     │                      │    core 2    ├── S-SERVICIOS (Kea DHCP, DNS con RPZ, gestión TI)
                │  borde y     │                      │              ├── S-RECURSOS  (Campus Virtual, Biblioteca, BD)
                │  bastión SSH │                      │              ├── S-CURSOS    (servidores de cursos)
                └───────┬──────┘                      └───┬──────┬───┘
                        │                                 │      └────── IDS-Suricata (copia del tráfico interno y del borde)
                ┌───────┴──────┐                  ┌───────┴──────┐
                │    SW-A1     │                  │    SW-A2     │
                │  pabellón 1  │                  │  pabellón 2  │
                └──┬────────┬──┘                  └──┬────────┬──┘
               Ubuntu-1   Kali-1                 Ubuntu-2   Kali-2
```

El prototipo corre en el **slice del VNRT** del laboratorio: 14 VMs, cada switch con Open vSwitch y cada servidor o host en su propia VM. Las Kali hacen de atacante interno. Las VMs se administran por una red de gestión fuera de banda que ningún script del proyecto toca.

### Plano de datos

| Switch | Tabla | Función |
|---|---|---|
| Acceso | 0 · Admisión (R1) | Solo 802.1X y ARP limitado; con sesión, ata IP + MAC + puerto y etiqueta la VLAN del pabellón |
| Acceso | 1 · Autorización y contención (R2, R3, R4) | Matriz rol × recurso; captura de lo denegado; contención de R3 (300); límite por origen de R4 (120, con meter) |
| Acceso | 2 · Entrega | Hacia el equipo o hacia el core |
| Core | 0 | Rutas por bloque de rol y pabellón, y por servidor; copia al IDS; límite agregado de R4 hacia un servidor (350, con meter) |
| Core SW-C1 | 0 · Borde (R5) | Salida a Internet con sesión (190); bloqueo de IP de la lista hacia y desde Internet (195 y 220) |

El tráfico autorizado no pasa por el controlador. Lo que sube (802.1X, DHCP, ARP y lo denegado) va limitado por meters y por un techo de Packet-In en cada switch.

### Direccionamiento

| Red | Rango | Uso |
|---|---|---|
| Usuarios | 10.16.0.0/16 | Un /20 por rol (10.16.16.0/20 Alumno, 10.16.48.0/20 Docente…) y un /24 por rol y pabellón |
| VLAN | 100 + pabellón; 999 | Solo entre switches; la 999 agrupa la cuarentena |
| Servidores | 10.200.0.0/16 | Una IP por servidor; cada recurso es un puerto |
| Control | 172.16.0.0/16 | OpenFlow in-band entre ONOS y los switches |
| Borde | 10.255.255.0/30 | Puerto interno `wan0` de SW-C1 hacia el NAT a Internet |

## Módulos

Cada módulo es una **app propia de ONOS** (bundle OSGi en Java 11) que usa solo la API pública del controlador; no se modifica ONOS. Comparten servicios y eventos por el bundle común `tel354-api`.

| Módulo | App | Función | Req. |
|---|---|---|---|
| M7 + M8 | `tel354.base` | Régimen base de cada switch al detectarlo, caminos fijos del core y reglas del borde con Internet | Todos (R5) |
| M1 | `tel354.m1` | Autenticador 802.1X, sesiones, relay DHCP y proxy ARP del gateway | R1 (R3) |
| M2 | `tel354.m2` | Tabla 1 con la matriz rol × recurso; cambios de política en caliente; denegación | R2 (R3) |
| M3 | `tel354.m3` | Contadores de las reglas vigiladas | R3 |
| M4a | `tel354.m4a` | Ventanas deslizantes de 10 s y 600 s; alertas del IDS | R3 (R5) |
| M4b | `tel354.m4b` | Tasa hacia cada servidor con umbral adaptativo; límites por origen y agregado con meters | R4 |
| M5 | `tel354.m5` | Incidentes, contención N0–N3, REST y consola de TI | R3 (R5) |
| M6 | servicio Python | Auditoría de todos los eventos en PostgreSQL | Todos |
| Borde | `r5-perimetral/` | NAT de SW-C1, listas de reputación, firmas de Suricata y RPZ del DNS | R5 |

## Resultados medidos en el slice

| Métrica | Meta | Medido |
|---|---|---|
| Latencia de autenticación (EAPOL-Start → sesión activa) | Media < 500 ms, p95 < 1 s | Media 236 ms, p95 288 ms (20 logins) |
| Accesos inválidos rechazados | 100 % | 9 de 9 (clave errada, usuario inexistente, inyección SQL y cuenta bloqueada) |
| Capacidad de logins | ≥ 7,8 logins/s en el campus | ≈ 21 por switch, ≈ 274 en el campus |
| Ocupación de la tabla del switch de acceso | ≤ 80 % | 30 entradas sin sesiones, +6 por sesión; peor caso 28 % |
| Tráfico no autorizado que pasa | Ninguno | 1 de 65 535 puertos (el único autorizado) |
| Detección y contención (R3) | < 1 s | Suplantación → contención en 171 ms |
| Estrés: dos atacantes a 10 veces el límite | Sin degradar lo legítimo | Tráfico legítimo 100 % atendido; máximo 105 eventos/s en ONOS |
| Caída de una instancia de ONOS | Sin intervención | Otra instancia toma el switch en ≤ 5 s; la sesión sigue |
| DDoS: falsos positivos (R4) | 0 % | 0 alarmas y 5 756 de 5 756 peticiones legítimas atendidas |
| DDoS: detección y límite por origen (R4) | Detección ≤ 15 s; límite ≤ 1 s | Alarma ~5 s después de cruzar el umbral; límite en 86–185 ms (media 132 ms) |
| DDoS distribuido (R4) | Lo entregado ≤ 4 000 pps | De ~8 150 a 4 000 pps al entrar el límite agregado (error ≤ 0,1 %) |
| DDoS: costo en el controlador (R4) | Sin aumento con el ataque | Ataque de 4 200 a 26 000 pps: CPU de ONOS ≤ 6,9 %, ciclo de M4b 45–74 ms |
| Salida a Internet (R5) | Solo con sesión | Sin sesión, sin ruta; con sesión, 20 de 20 conexiones |
| Bloqueo de IP de la lista en el borde (R5) | 100 % | 100 % bloqueado, 0 % de falsos positivos |
| Equipo comprometido: del IDS al bloqueo (R5) | < 1 s | 112 ms |
| Actualización de las listas (R5) | Sin reinstalar | Reglas en el switch a los 813 ms |

## Contenido del repositorio

| Ruta | Contenido |
|---|---|
| [`tel354-campus-sdn/`](tel354-campus-sdn/) | **Código del prototipo (v10.6.1)**: apps de ONOS, servicios, scripts de despliegue y pruebas |
| `G1_ Rubrica_Ex1_TEL354_2026-2_EVIDENCIAS.xlsx` | Rúbrica con autoevaluación del Ex1 |

```
tel354-campus-sdn/
├── comun/                    API común, régimen base, clúster, configuración, base de datos y topología
├── r1-identidad/             M1, FreeRADIUS, OpenLDAP, Kea y el cliente del host
├── r2-autorizacion/          M2
├── r3-ataques-encubiertos/   M3, M4a, M5, M6 e IDS
├── r4-ddos/                  M4b, parámetros y pruebas de R4
├── r5-perimetral/            Borde de SW-C1, listas de reputación, firmas del IDS, RPZ y pruebas de R5
├── scripts/                  Certificados, pruebas unitarias, DNS y recursos de prueba
└── docs/                     Guías de despliegue y de pruebas
```

## Cómo replicarlo

1. Preparar las 14 VMs del slice y copiar `tel354-campus-sdn/` en `/root/` de cada una.
2. Seguir el **manual breve de despliegue** de [`tel354-campus-sdn/README.md`](tel354-campus-sdn/README.md): switches, servidores, identidad, clúster de ONOS y apps, en ese orden.
3. Iniciar sesión desde un host con `bash r1-identidad/host/login.sh ens4` (por ejemplo, `alumno01` / `Alumno2026!`).
4. Para R5 y R4, seguir en ese orden [`docs/GUIA_R5_BORDE_v10.5.md`](tel354-campus-sdn/docs/GUIA_R5_BORDE_v10.5.md) y [`docs/GUIA_R4_DDOS_v10.6.md`](tel354-campus-sdn/docs/GUIA_R4_DDOS_v10.6.md). No probar R4 y R5 a la vez.

La guía completa, con el resultado esperado de cada paso, es [`docs/DESPLIEGUE_LAB6.md`](tel354-campus-sdn/docs/DESPLIEGUE_LAB6.md). Cada carpeta tiene su propio README.

## Equipo

| Integrantes | |
|---|---|
| Ccaico Intuscca, Oshin Milagros | Flores Granda, Jhenifer Del Rosario |
| Gutarra Bendezú, Alejandro Emanuel | Palomino Pérez, Juan Manuel |

Docente: Christian Isaac Quispe Ordoñez · Coach: Jhon Branko Zambrano Linares

<div align="center">
<br>
<sub>Proyecto académico · TEL354 · PUCP 2026-2</sub>
</div>
