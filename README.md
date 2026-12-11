<div align="center">

# Red de campus SDN · Zero Trust

### Arquitectura de red de campus universitario basada en SDN/OpenFlow, con autenticación 802.1X y control de acceso dinámico por rol

**TEL354 · Redes Definidas por Software**<br>
Pontificia Universidad Católica del Perú · 2026-2 · **Grupo 01**

<br>

[![ONOS](https://img.shields.io/badge/ONOS-2.7.0-0B5394?style=for-the-badge)](https://opennetworking.org/onos/)
[![OpenFlow](https://img.shields.io/badge/OpenFlow-1.3-2E7D32?style=for-the-badge)](https://opennetworking.org/)
[![Open vSwitch](https://img.shields.io/badge/Open%20vSwitch-2.17-455A64?style=for-the-badge)](https://www.openvswitch.org/)
[![Java](https://img.shields.io/badge/Java-11-F57C00?style=for-the-badge)](https://openjdk.org/projects/jdk/11/)

</div>

---

## Contexto

En una red de campus tradicional, cualquier equipo conectado a una toma de red recibe conectividad: la red **confía por ubicación**. Este proyecto propone una red de campus basada en **SDN** con un enfoque **Zero Trust**: ningún equipo recibe acceso por estar conectado; cada usuario debe **autenticarse** y la red le concede **solo lo que su rol permite**, vigilando además lo que hace con ese acceso.

## Requerimientos

| | Requerimiento | Alcance del Grupo 01 |
|:-:|---|---|
| **R1** | Control de acceso por rol: 802.1X y sesión con IP según rol y pabellón | Implementado y validado |
| **R2** | Restricción de recursos privilegiados según rol y cursos | Implementado y validado |
| **R3** | Detección y mitigación de ataques encubiertos de usuarios autenticados | Implementado y validado |
| **R4** | DDoS de fuerza bruta | Contemplado en el diseño |
| **R5** | Seguridad perimetral | Contemplado en el diseño |

## Cómo funciona

Cuando un switch se conecta, el controlador le instala su **régimen base** (las reglas que no dependen de ningún usuario). Un equipo recién conectado **no tiene red**: se autentica con **802.1X**, ONOS valida las credenciales contra FreeRADIUS (contraseña en OpenLDAP, rol en PostgreSQL), le entrega una IP de su rol por DHCP y solo entonces instala en el switch de acceso las reglas de su sesión. Lo que el rol no permite se descarta en el switch; los intentos repetidos alimentan la detección de R3, que contiene al usuario de forma escalonada.

## Plataforma

| Área | Tecnología |
|---|---|
| Controlador | Clúster de 3 ONOS 2.7.0 y 3 Atomix 3.1.9 en Docker; apps propias en Java 11 (OSGi) |
| Plano de datos | Open vSwitch 2.17 · OpenFlow 1.3 · control in-band |
| Identidad y direcciones | IEEE 802.1X (EAP-TTLS) · FreeRADIUS 3.2 · OpenLDAP · PostgreSQL 14 · Kea DHCP |
| Detección | Apps M2, M3, M4a y M5 · IDS Suricata |
| Entorno de pruebas | Slice del VNRT del laboratorio (14 VMs) |

## Contenido del repositorio

| Ruta | Contenido |
|---|---|
| [`tel354-campus-sdn/`](tel354-campus-sdn/) | **Código del prototipo (v10.4)**: apps de ONOS, servicios, scripts de despliegue y pruebas. Su README tiene el manual de instalación y ejecución. |
| `nftables.conf` | Reglas de `nftables` del bastión del slice (port forwarding SSH hacia las VMs y NAT de la red de gestión). Revisar que las direcciones coincidan con la red de gestión del slice antes de usarlo. |
| `G1_ Rubrica_Ex1_TEL354_2026-2_EVIDENCIAS.xlsx` | Rúbrica con autoevaluación del Ex1. |

Para replicar el prototipo, empezar por [`tel354-campus-sdn/README.md`](tel354-campus-sdn/README.md).

<div align="center">
<br>
<sub>Proyecto académico · TEL354 · PUCP 2026-2</sub>
</div>
