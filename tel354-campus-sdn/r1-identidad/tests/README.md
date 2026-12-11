# tests · Pruebas de R1

Herramientas que prueban la cadena de autenticación y el DHCP por separado, sin un host real. Se escribieron para la maqueta: en el slice las pruebas funcionales se hacen con `login.sh` (ver el README principal).

| Archivo | Qué prueba |
|---|---|
| `r1_radius.py` | Batería de credenciales válidas e inválidas contra FreeRADIUS con `eapol_test` (tasa de bloqueo) y latencia de autenticación |
| `eap/*.conf` | Configuraciones de `eapol_test`: cuentas válidas, clave errada, usuario inexistente, inyección SQL, clave vacía y bloqueo |
| `dhcp_relay_test.py` | Kea con la opción 82, como la usa M1: la IP concedida debe pertenecer al pool del rol y pabellón |
| `latencia_m1.py` | Latencia EAPOL-Start → sesión ACTIVA a partir del log de ONOS |
