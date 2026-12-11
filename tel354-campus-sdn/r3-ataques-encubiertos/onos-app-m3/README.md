# onos-app-m3 · M3: monitoreo de contadores (tel354.m3)

Lee cada 5 s, del almacén de ONOS y sin mensajes extra a los switches, los contadores de las reglas que M5 le pide vigilar (la 301 de una sesión en N2). Si crecen, el usuario sigue intentando destinos internos aunque el switch los descarte, y M5 renueva la contención.

Publica `CounterService` y el evento `CounterDelta` (`tel354-api`). Se instala con `instalar_r3.sh` y su log se ve con `onos-logs "M3" 5`.
