# r1-identidad · R1: control de acceso por rol

Un equipo conectado a un puerto de acceso no tiene red hasta que su usuario se autentica con 802.1X. Con el Access-Accept, M1 abre la sesión con el rol que resolvió PostgreSQL, el relay DHCP le entrega una IP del pool de su rol y pabellón (10.16.‹16k + p›.0/24) e instala las reglas de la sesión. Cinco fallos en 10 min bloquean la cuenta 15 min.

| Subdirectorio | Contenido |
|---|---|
| [`onos-app-m1/`](onos-app-m1/README.md) | M1 (`tel354.m1`): autenticador 802.1X, sesiones, relay DHCP y proxy ARP |
| [`servicios/`](servicios/README.md) | FreeRADIUS, OpenLDAP y Kea |
| [`host/`](host/README.md) | Cliente del usuario: `login.sh` y `logout.sh` |
| [`tests/`](tests/README.md) | Pruebas de la cadena de autenticación y del DHCP |
| [`diagnostico/`](diagnostico/README.md) | Sesión manual sin autenticación (solo para aislar fallas en la maqueta) |

## Flujo

| Fase | Qué ocurre | Reglas en el switch de acceso |
|---|---|---|
| Autenticación | EAPOL (regla 900) ↔ RADIUS; LDAP valida la clave y PostgreSQL da el rol | — |
| Sesión | Access-Accept → sesión AUTENTICADA | 525 (DHCP → M1), 505 (IP ajena → controlador) |
| Dirección | DHCP con opción 82 → Kea → DHCPACK → sesión ACTIVA | 520 (IP + MAC + puerto → VLAN), 110 por curso, 200 y 190 (entrega) |
| Cierre | Logoff, Session-Timeout o caída del puerto | Se retiran las reglas de la sesión |

La contraseña viaja dentro del túnel EAP-TTLS hasta FreeRADIUS: ONOS nunca la ve.
