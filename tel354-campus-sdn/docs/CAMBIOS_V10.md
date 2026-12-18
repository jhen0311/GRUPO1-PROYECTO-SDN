# Cambios de las versiones 10 a 10.3 (observaciones de la presustentación del LAB7)

La v10 responde a las observaciones O1–O4 de los JPs (traspaso del 29/11/2026) con los cambios C1–C5 acordados. No cambia el diseño: rol × recurso en la Tabla 1, VLAN por pabellón (100 + p) solo entre switches, reglas de sesión de M1 y contención de M5.

## Resumen

| # | Cambio | Resultado |
|---|---|---|
| C1 | Una IP por servidor; el recurso se distingue por el puerto. Log de acceso en el servicio de recursos | Implementado |
| C2 | Las reglas del core que hacen push VLAN (205 y 200 de pools) solo aceptan tramas sin VLAN | Implementado |
| C2b | La regla 520 de M1 (anclaje del acceso) solo acepta tramas sin VLAN | Implementado |
| C3 | Demostración en vivo contra «hardcodeado» | Guion en la guía de la demo |
| C4 | Retiro de la contención de M5 al cerrar sesión | Ya implementado en M5; se valida con P6 |
| C5 | ARP directo del host al DNS | Corregido en la v10.2 (la v10.1 actuaba sobre el mecanismo equivocado) |
| D1 | Criticidad de M5 por servidor (consecuencia de C1) | Implementado |

## Lo que cambió

| Archivo | Cambio | Motivo |
|---|---|---|
| `comun/onos-app-base/src/.../nucleo/Regla.java` | Nuevo valor `VLAN_NINGUNA` (trama sin VLAN) | C2 |
| `comun/onos-app-base/src/.../Traductor.java` | `VLAN_NINGUNA` → `matchVlanId(VlanId.NONE)` | C2 |
| `comun/onos-app-base/src/.../nucleo/Regimen.java` | La 205 y las seis 200 de pools de cada pabellón exigen trama sin VLAN | C2: como máximo un tag en el core por construcción, sin depender de que las 210 atrapen antes lo etiquetado. Evidencia del antes: `ofproto/trace` en SW-C2 con `dl_vlan=5` salía con `dl_vlan=101,dl_vlan1=5` |
| `comun/onos-app-base/banco/.../VlanId.java`, `src/test/.../RegimenPrueba.java` | `VlanId.NONE` en el doble de prueba; nueva verificación «las 7P reglas con push VLAN exigen trama sin VLAN» | Pruebas sin ONOS: `probar_base.sh` y `banco.sh` (52/52) pasan |
| `r1-identidad/onos-app-m1/src/.../onos/PlataformaOnos.java` | La 520 exige trama sin VLAN | C2b: OVS aceptaba en la 520 una trama ya etiquetada por el host y le apilaba otra VLAN. Ahora esa trama cae en la 505 (controlador, con meter) y M1 la ignora (ya descartaba tramas etiquetadas) |
| `comun/db/08_una_ip_por_servidor.sql` (nuevo) | Migración idempotente de la tabla `recurso` (y del nombre del curso CUR03) | C1, para la base ya cargada. Los ids no cambian: `permiso_rol` y las cookies de M2 siguen valiendo |
| `comun/db/03_seed_demo.sql` | Mismos valores para instalaciones nuevas | C1 |
| `comun/config/recursos_slice.json` | Catálogo con una IP por servidor | C1 (lo lee `recursos.py`) |
| `comun/config/topologia_slice.json` | S-RECURSOS solo con 10.200.1.10 y S-CURSOS solo con 10.200.2.10 | C1: el core tiene un destino fijo por servidor |
| `comun/config/slice.env`, `una_instancia.env` | `IP_BIBLIOTECA`, `IP_BD_*`, `IP_NUBE_TEL141`, `IP_CURSO3` apuntan a la IP de su servidor | C1 (zona DNS) |
| `scripts/servicios/recursos.py` | Línea `[acceso]` por conexión (hora UTC, origen, recurso, destino); 8443 como puerto web; el 22 ocupado se informa como `[sshd]` | C1: evidencia de llegada al recurso (nivel 3, además de tcpdump y ss) |
| `scripts/servicios/dnsmasq.conf`, `comun/topo/servicios_coubicados.sh` | Biblioteca en 10.200.1.10; `ip addr replace` para IPs repetidas | C1 en la maqueta de Mininet |
| `r3-ataques-encubiertos/config/r3-netcfg.json`, `onos-app-m5/.../M5Config.java` | Criticidad: 10.200.1.10/32 CRITICO; se quitan las /32 de 10.200.1.20, .30 y .40 | D1: con una IP compartida, la criticidad es la del servidor (la de su servicio más crítico). Un ataque Intermedio contra la Biblioteca pasa de N1 a N2; el escaneo de puertos sigue en N1 |
| `docs/DESPLIEGUE_LAB6.md`, README de M2 y M6 | Denegación de prueba hacia 10.200.1.10:5432 | C1 |
| Guía de la demo del LAB7 (docx, fuera del repositorio) | 35 reemplazos de IP y puerto resaltados; checklist del core (33 y 32); nota del caso 1; sección nueva de C3 | C1 y C3 |

No se tocaron, a propósito: `GUIA_LAB5/6` y `MANUAL_PRUEBAS_R2.md` (son de etapas anteriores), los datos de prueba de M2, M5 y M6 (usan sus propios datos), `base_auto.py`/`base_slice.py` (solo diagnóstico) y `LLSD_R3.md` (documento de diseño: se actualiza en el informe).

## Análisis cuantitativo

Reglas del core: $N_{core} = 9P + D + 1 + s$, con $D = \sum_{servidores} n_{IP} + N_{ctl}$ y $s = 1$ si hay salida por defecto.

| | D | SW-C2 | SW-C1 |
|---|---|---|---|
| v9 (una IP por recurso) | 14 + 4 = 18 | 38 | 37 |
| v10 (una IP por servidor) | 9 + 4 = 13 | 33 | 32 |

$D$ pasa de $O(R)$ (recursos) a $O(S)$ (servidores): agregar un recurso a un servidor existente no cuesta reglas en el core, solo su fila en `recurso` y sus reglas 100. La Tabla 1 no cambia (13 permisos + 8 comunes = 21). C2 y C2b no cambian el número de reglas: solo endurecen el match.

## Despliegue

Antes: 0 sesiones abiertas. Copiar el v10 en `/root/tel354-campus-sdn` de VM-CLUSTER, S-IDENTIDAD, S-SERVICIOS, S-RECURSOS y S-CURSOS.

1. S-IDENTIDAD: `su - postgres -c "psql -d campus -v ON_ERROR_STOP=1" < comun/db/08_una_ip_por_servidor.sql`
2. S-RECURSOS: quitar 10.200.1.20/30/40 del netplan (`sed`) y en caliente (`ip addr del`, sin `netplan apply`); relanzar `tel354-recursos`.
3. S-CURSOS: lo mismo con 10.200.2.20/30.
4. S-SERVICIOS: `bash scripts/servicios/setup_dns.sh`.
5. VM-CLUSTER: `instalar_base.sh` (compila; regenera la network config con D = 13). Al reinstalar tel354.base, ONOS retira en cascada M1, M2, M4a y M5: luego `instalar_m1.sh` (compila, por C2b) e `instalar_r3.sh --sin-compilar m2 m4a m5` (carga también `r3-netcfg.json`). M3 no depende de tel354.base. M5 no necesita recompilarse: manda la network config.

## Pruebas

| # | Prueba | Qué debe verse |
|---|---|---|
| V1 | `onos-cli todos tel354:base` | 7/7 y 2/2 en acceso; 33/33 en SW-C2 y 32/32 en SW-C1 |
| V2 | dump-flows de las 200/205 de los cores | `vlan_tci=0x0000/…` en las 7P reglas con push |
| V3 | El mismo `ofproto/trace` de SW-C2 con `dl_vlan=5` | Ya no hay `push_vlan`: termina en la 190 (sale con su única etiqueta) o en drop |
| V4 | `ofproto/trace` en SW-A1 con `dl_vlan=5` y la IP/MAC de una sesión | Cae en la 505 (CONTROLLER), sin push |
| P1 | `tcpdump -e -nn -i ens4` en SW-A1 durante un curl | Ida sin tag; vuelta con una sola `vlan 101` |
| P4/P5 | alumno01: 443 y 8443 responden; 5432 da salida 28 y DROP 150 con `tp_dst=5432`. docente01: 5432 conecta | Mismo comportamiento con una IP por servidor; líneas `[acceso]` en S-RECURSOS |
| P6 | Escenario B (IP agregada) y logout antes de que venza la contención | Las reglas 300–302 desaparecen y el log de ONOS dice `M5: sesión N cerrada: reglas de … retiradas` |
| P7 | Borrar a mano el destino fijo de 10.200.1.10 en SW-C2 | ONOS lo reinstala en segundos (a lo sumo en el ciclo de conciliación de 30 s) |
| C5 | Tras el login, consultar el DNS e `ip neigh show dev ens4` | Solo aparece 10.16.0.1 (el host no pregunta por 10.200.0.14) |

## v10.1: correcciones que salieron del despliegue en el slice

| Archivo | Cambio | Motivo (evidencia del 29/11) |
|---|---|---|
| `comun/onos-app-base/instalar_base.sh` | Tras retirar la versión anterior, espera a que ONOS confirme que la app ya no existe; instala con hasta tres intentos y muestra el código y la respuesta de ONOS si falla | En el clúster, el POST a los 3 s de la desinstalación falló en silencio y el script terminó con un `JSONDecodeError`; hubo que instalar a mano |
| `r1-identidad/onos-app-m1/src/.../onos/PlataformaOnos.java`, `M1Manager.java` | M1 registra los puertos que un rebote dejó abajo y, al detenerse, los enciende (`encenderPendientes`) antes de cancelar su temporizador | Al reinstalar tel354.base, M1 cerró la sesión 100 por EXPIRACION (rebote: puerto abajo) y 0,7 s después ONOS lo desactivó en cascada: el encendido nunca se ejecutó y el puerto 2 de SW-A1 quedó en `PORT_DOWN`; el login no llegaba a M1 |
| `r1-identidad/host/dhclient-hook-tel354`, `interfaz.sh`, `login.sh`, `wpa_accion.sh`, `logout.sh` | Con systemd-resolved, el hook ya no registra el DNS de la interfaz de datos; `login.sh` y `wpa_accion.sh` lo registran con `resolvectl dns` después de agregar la ruta 10.0.0.0/8, y `logout.sh` lo retira con `resolvectl revert` | C5: dhclient registraba 10.200.0.14 antes de la ruta; resolved consulta amarrado a ens4 y, sin ruta, Linux busca el DNS por ARP. Evidencia: tres `ArpProbe … busca 10.200.0.14` en M1 a los 80 ms de ACTIVA y `10.200.0.14 FAILED` en `ip neigh`. Cada login sumaba además un destino falso al escaneo de red de M4a |

Despliegue de la v10.1: sin sesiones abiertas, en VM-CLUSTER `instalar_m1.sh` (compila) y luego `instalar_r3.sh --sin-compilar m2 m4a m5`, porque M2, M4a y M5 dependen de M1 y ONOS los retira en cascada. En los hosts basta copiar `r1-identidad/host/`: el hook nuevo lo instala `login.sh` en el siguiente login.

## v10.2: correcciones posteriores a la v10.1

| Archivo | Cambio | Motivo (evidencia del 29/11) |
|---|---|---|
| `r1-identidad/host/dhclient-hook-tel354` | Con systemd-resolved, además de anular `make_resolv_conf`, borra `new_domain_name_servers`, `new_domain_search` y `new_domain_name` en la interfaz de datos | El registro temprano del DNS no lo hacía `make_resolv_conf` (el hook `resolved-enter` de Ubuntu ya lo anula), sino el exit hook `resolved` (`resolvectl dns "$ifindex" $DNS`, con `DNS="$new_domain_name_servers"`). Los hooks corren en el mismo shell: sin esas variables, el exit hook no registra nada y `login.sh` lo registra después de la ruta. En Kali (sin systemd-resolved) no cambia nada |
| `comun/lib/reinstalar_app.sh` (nuevo), `instalar_m1.sh`, `instalar_m2.sh`, `instalar_m5.sh`, `instalar_r3.sh` | La misma espera y los mismos reintentos que `instalar_base.sh` (v10.1), en una función común | Al reinstalar M1 en la v10.1, `instalar_m1.sh` y `instalar_m2.sh` fallaron en silencio igual que antes `instalar_base.sh`, e `instalar_r3.sh` se detuvo; hubo que instalar M1, M2, M4a y M5 a mano |

Despliegue de la v10.2: repartir el zip a VM-CLUSTER y a los cuatro hosts (descomprimir encima). En los hosts, `login.sh` instala el hook nuevo en el siguiente login. En VM-CLUSTER no hay que reinstalar nada: los instaladores corregidos se usan la próxima vez.

## v10.3: maestría automática por región

| Archivo | Cambio | Motivo |
|---|---|---|
| `comun/cluster/maestria.py` (nuevo) | Crea una región por pabellón (sus switches de acceso) y una por core, cada una con su orden de instancias; activa el balanceo por regiones del MastershipManager (`useRegionForBalanceRoles`) y la app `org.onosproject.mlb`. Idempotente; `--plan` solo muestra el cálculo. Usa la primera instancia que responda | Hasta la v10.2 no había política de maestría: la elegía ONOS al conectarse cada switch, y al volver una instancia caída nadie le devolvía sus switches (29/11: onos-1 se quedó con los cuatro y hubo que usar `device-role`, que no persiste) |
| `comun/cluster/vigia.sh` (nuevo) y `cluster.sh vigia` | Servicio systemd `tel354-vigia`: cuando arranca un contenedor onos-N (docker start, reinicio por la política o reinicio de la VM) restablece su in-band y, con la instancia READY, reaplica la maestría | El in-band vive en el namespace del proceso y se pierde en cada arranque; antes se restablecía a mano con `cluster.sh inband` |
| `comun/cluster/cluster.sh` | Subcomandos `maestria` y `vigia` | — |

**Orden de instancias, derivado de la topología** (no se escribe a mano): pabellón p → primaria = instancia (p mod n) de [onos-1 … onos-n]; las demás en orden ascendente, o descendente si ⌊p/n⌋ es impar. Core → primaria = la instancia con enlace in-band directo a ese core. En el slice: P1 onos-2 → onos-1 → onos-3; P2 onos-3 → onos-1 → onos-2; C1 onos-1 → onos-2 → onos-3; C2 onos-3 → onos-1 → onos-2 (el reparto que ya se usaba). La configuración crece con los pabellones (O(P)), no con los switches.

**Campus (13 pabellones × 4 switches, n = 3):** primarias 5/4/4 pabellones; ante la caída de cualquier instancia, las otras dos quedan con 7 y 6 pabellones (28 y 24 switches), sin que una sola absorba toda la carga.

**Primera prueba en el slice (04/12/2026, con `maestria.sh`, equivalente, e in-band manual):** `docker stop onos-2` a las 00:31:25 → SW-A1 pasa a onos-3 a las 00:31:41 (elección de emergencia, 16 s) → `mlb` lo mueve a onos-1, la segunda de P1, en ≤ 40 s. `docker start onos-2` → READY en 30 s → tras el in-band, SW-A1 vuelve a onos-2 en 35 s, sin `device-role` ni `balance-masters`. tel354.base en onos-2: SW-A1 con 7/7 reglas y 2/2 meters; 30 entradas en el switch (28 + 2 LLDP/BDDP del núcleo de ONOS).

### Correcciones hechas durante las pruebas de la v10.3

| Archivo | Cambio | Motivo |
|---|---|---|
| `comun/cluster/maestria.py` | `Content-Type: application/json` solo en las peticiones con cuerpo; las peticiones no usan el proxy del sistema | Con la primera versión, la REST de ONOS 2.7 respondía 415 a los GET sin cuerpo que llevaban ese encabezado, y el script terminaba en «ninguna instancia de ONOS responde por REST» |
| `comun/cluster/vigia.sh` | El in-band se reintenta cada 5 s hasta 5 min y solo se da por bueno si `inband` está UP y tiene la ruta a 10.200.0.0/16 | Tras un `kill -9`, el kernel tarda en destruir el namespace del proceso anterior y su macvlan con la misma MAC (medido: unos 110 s). Mientras tanto, subir la nueva falla con `RTNETLINK answers: Address already in use`: la interfaz queda creada y con IP, pero DOWN y sin ruta, y la primera versión la daba por buena |
| `comun/cluster/vigia.sh` | READY se consulta en la REST de la propia instancia | Las demás instancias siguen viendo READY a la que acaba de caer durante unos segundos; la primera versión reaplicaba la maestría antes de que la instancia nueva arrancara |

La REST simulada de las pruebas fuera del slice ahora responde 415 como ONOS: con ella, la primera versión falla igual que en el slice y la corregida pasa.

**Pruebas en el slice (04/12/2026, sin comandos manuales):**

| Prueba | Resultado |
|---|---|
| Caída abrupta con la primera versión del vigía | `kill -9` de onos-2 a las 02:19:43; SW-A1 en onos-1 a las 02:19:49. Docker reinició onos-2, pero el vigía dejó `inband` DOWN (`Address already in use`) y dio un READY falso: SW-A1 siguió en onos-1 más de 8 min (onos-2 con 0 switches y SW-A1 en `?` y 7/0 en su vista) |
| Pasada inicial del vigía corregido | Al reiniciar el servicio, el vigía encontró a onos-2 sin in-band válido y lo restableció: `inband` UP con 172.16.0.12/16, maestría «sin cambios» y HTTP 200 a las 02:33:29, SW-A1 en onos-2 a las 02:34:47 con 7/7 y 2/2 |
| Caída abrupta con el vigía corregido | `kill -9` a las 02:36:02 → SW-A1 en onos-1 a las 02:36:07 (≤ 5 s) → el vigía detecta el arranque a las 02:36:04.02 → 21 intentos con `Address already in use` → in-band a las 02:37:57.76 → READY a las 02:37:58.26 → `mlb` activa a las 02:37:58.59 → SW-A1 de vuelta en onos-2 entre 02:38:28 y 02:38:33 (2 min 31 s desde la caída). Masters del diseño; tel354.base de SW-A1 con 7/7, 2/2 y convergencia de 28 ms (las reglas ya estaban en el switch) |
| Reinicio con `docker restart onos-2` | Orden a las 02:44:34.883; el proceso termina a las 02:44:45.260 (+10,4 s: ONOS no atiende el SIGTERM y Docker lo mata con SIGKILL al vencer los 10 s de gracia); SW-A1 en onos-1 a las 02:44:48.358 (3,1 s después de morir el proceso); el contenedor arranca a las 02:44:45.738 (0,5 s) y el vigía lo detecta a las 02:44:46.189; 21 intentos con `Address already in use` e in-band a las 02:46:39.994 (113,8 s); READY a las 02:46:40.409, `mlb` a las 02:46:40.636 y SW-A1 de vuelta en onos-2 a las 02:47:14.653 (34 s después; 2 min 40 s desde la orden). Masters del diseño |

**Lectura.** El control de SW-A1 pasa a la segunda instancia unos 3–5 s después de que muere el proceso: es el tiempo que importa para la disponibilidad. El regreso a la instancia primaria (unos 2,5 min) solo restablece el reparto del diseño. Lo domina la espera del kernel para liberar la macvlan anterior, que fue la misma en las dos mediciones (113,7 y 113,8 s), así que parece un temporizador y no un azar; `dmesg` no mostró `waiting for … to become free` y la causa exacta no se verificó (una hipótesis: el namespace sigue vivo mientras expiran conexiones TCP huérfanas). `docker restart` no es una parada ordenada: ONOS no recibe el SIGTERM (el proceso principal del contenedor no lo reenvía) y Docker lo mata a los 10 s, de modo que se comporta como un `kill -9` con 10 s de retraso, durante los cuales SW-A1 sigue asignado a una instancia que se está apagando. En la prueba con `maestria.sh` el regreso fue de 35 s porque el in-band se restableció a mano minutos después, cuando el kernel ya había liberado la interfaz. Mejoras posibles, no implementadas: crear los contenedores con `--init` para que ONOS reciba el SIGTERM, y averiguar qué retiene el namespace.

## Resultados medidos en el slice (29/11/2026)

| Prueba | Resultado |
|---|---|
| Régimen base | SW-C2 33/33 y SW-C1 32/32 (antes 38 y 37); acceso 7/7 y 2/2 |
| C1, migración en caliente | `policy_changed` y `Tabla 1: +5 -5` en cada acceso: 3 reglas de la Biblioteca (ALUMNO, JP, DOCENTE), 1 de la BD académica y 1 de la BD administrativa; 21 reglas en total |
| C2, reglas del core | 14 reglas con `vlan_tci=0x0000/0x1fff` en cada core (7P) |
| C2, trace en SW-C2 con `dl_vlan=5` | Antes: regla 200 → `push_vlan` → `dl_vlan=101,dl_vlan1=5`. Después: regla 190, `Final flow: unchanged`, sin push |
| C2b, trace en SW-A1 con `dl_vlan=5` | La 520 (con `vlan_tci=0x0000/0x1fff`) no la acepta: cae en la 505 (`meter:2`, `CONTROLLER`), sin push |
| P1, uplink de SW-A1 | 10 paquetes de una conexión: 5 de ida sin etiqueta y 5 de vuelta con una sola `vlan 101` |
| P4/P5 | 443 y 8443 en 10.200.1.10 responden; 5432 da salida 28 y DROP 150 con `tp_dst=5432`, `hard_timeout=8`; el log `[acceso]` de S-RECURSOS registra 443 (puerto origen 60344, el mismo de la captura P1) y 8443, y nada en 5432 |
| P6 (C4) | BindingViolation a las 11:39:03.925; incidente 57 SUPLANTACION a +104 ms; N2 con 4 reglas a +171 ms; logout a los 81 s: `reglas de incidente 57 … retiradas` y 0 reglas 300–302 en SW-A1 |
| P7 | Destino fijo de 10.200.1.10 borrado a mano en SW-C2 a las 06:45:16.110; a las 06:45:18.141 estaba de vuelta con la misma cookie y `duration=2.022 s`, es decir, reinstalado unos 10 ms después del borrado (ONOS reacciona al aviso de regla removida, `send_flow_rem`) |
| C5 (v10 y v10.1) | Reproducido: `10.200.0.14 FAILED` y tres ArpProbe en cada login (con la v10.1, a +116 ms de ACTIVA en la sesión 102) |
| C5 (v10.2, probado en Ubuntu-1) | `ip -ts monitor`: IP a las 07:46:47.232, ruta `10.0.0.0/8 via 10.16.0.1` a las 07:46:47.263 (+31 ms), único ARP hacia 10.16.0.1; ninguna línea con 10.200.0.14. `paideia.campus.pucp.edu.pe` resuelve a 10.200.1.10 en 5,4 ms por ens4 |
| Puertos al detenerse M1 (v10.1) | Revocación de la sesión 103 (puerto abajo 5 s) y desactivación de M1 dentro de la ventana: `CERRADA … (REVOCACION)` a las 12:49:42.636, `puerto of:0000000000000001/2 encendido al detenerse (rebote interrumpido)` a las 12:49:44.057 y `M1 detenido` a las 12:49:44.102; el puerto quedó `LIVE` |
| Caída de onos-2 por memoria | Al reinstalar varias apps seguidas, el kernel mató el ONOS de onos-2 (`Out of memory: Killed process … java`, 1,6 GB); Docker lo reinició y onos-1 asumió los cuatro switches sin cortar el servicio. Con 7,8 GiB de RAM, sin swap, quedaban 636 MiB disponibles. Se agregaron 4 GB de swap (`swappiness=10`), se reiniciaron onos-3 y onos-1 de uno en uno y se restableció la maestría del diseño: cada ONOS bajó a unos 900 MiB y la RAM disponible subió a 1,6 GiB |

## Notas

- **C4.** `M5Manager.alSesion()` ya retira las reglas de la sesión al recibir `SESSION_CLOSED`. Limitación: el evento es local a la instancia que atiende la sesión; si la maestría del switch cambiara entre la contención y el logout, las reglas durarían hasta su `hard_timeout` (≤ 3600 s).
- **C5.** Dos hipótesis fueron incorrectas: una ruta sin gateway dejada por las pruebas manuales (el ARP ocurría en cada login normal) y que el DNS lo registraba `make_resolv_conf` (lo registraba el exit hook `resolved`). La causa y la corrección están en la sección v10.2.
- **Pendientes conocidos (sin cambio de código).** `tel354:base` sigue mostrando, en cada instancia, los switches de los que fue master antes de un cambio de maestría (el estado solo se borra si el switch desaparece); solo el master actúa sobre cada switch (`isLocalMaster`), así que es solo de presentación. Memoria de VM-CLUSTER: por defecto cada JVM puede crecer hasta cerca de un cuarto de la RAM que ve, y tres ONOS más tres Atomix superan los 7,8 GiB; la swap es un colchón, y la solución de fondo es limitar el heap de cada ONOS al crear los contenedores en `cluster.sh`. Reiniciar los ONOS de uno en uno antes de una demo devuelve la memoria acumulada por reinstalaciones.

## v10.4-máscara · Direccionamiento por puertos cableados (/20 por rol, /24 por pabellón)

Responde a la observación del jurado (el plan reservaba demasiadas IP). El pool se dimensiona por puertos cableados (180 por pabellón, A4) y no por cuentas. Se conserva la fórmula 16k + N, trasladada al **tercer** octeto: IP = 10.16.(16k + N).h.

| Elemento | v10.3 | v10.4-máscara |
|---|---|---|
| Bloque del rol (máscara que recibe el host) | 10.(16k).0.0/12 | 10.16.(16k).0/20 |
| Pool del pabellón N | 10.(16k+N).0.0/16 | 10.16.(16k+N).0/24 (Kea: .10 a .250) |
| Gateway virtual del rol | 10.(16k).0.1 | 10.16.(16k).1 (MAC sin cambio) |
| Cuarentena (k = 7) | 10.(112+N).0.0/16 | 10.16.(112+N).0/24 |
| Reglas | 21 en la Tabla 1; 9P + D + 1 + s en el core | **Iguales**: solo cambia la máscara del match |

| Archivo | Cambio |
|---|---|
| `comun/tel354-api/.../Pipeline.java` | `gateway()` = 10.16.b.1; `esGateway()` lee el tercer octeto; constante `PREFIJO_USUARIOS` |
| `r1-identidad/.../ProxyArp.java`, `GestorSesiones.java` | Gateway 10.16.b.1 y suplantación inequívoca del gateway con el nuevo plan |
| `r2-autorizacion/.../nucleo/Tabla1.java` | Regla 100: `ip src 10.16.b.0/20` |
| `comun/onos-app-base/.../nucleo/Regimen.java` | Reglas 200, 205 y 210 del core: `/24` (la condición «sin VLAN» de C2 no cambia) |
| `r1-identidad/servicios/kea/gen_kea_conf.py` | Subnet /20 por rol, pool /24 por pabellón, routers 10.16.b.1 |
| `r2-autorizacion/proactivo/*.py`, `comun/db/03_seed_demo.sql`, pruebas de M2 | Mismo plan (puentes antiguos, dato de demo y valores esperados) |

Pruebas sin slice: `banco.sh` de tel354.base (52/52), `probar_m2.sh` (Tabla1Prueba), R2Prueba y RegimenPrueba: todas pasan.

Despliegue (sin sesiones abiertas): S-SERVICIOS `setup_kea.sh` y borrar los leases viejos; VM-CLUSTER `instalar_api.sh`, `instalar_base.sh`, `instalar_m1.sh`, `instalar_m2.sh` e `instalar_r3.sh m3 m4a m5`. Los hosts no cambian: la máscara /20 y el gateway llegan por DHCP.

## v10.4 · Parche del 06/12/2026 (validación en el slice)

| # | Cambio | Archivos | En el slice |
|---|---|---|---|
| C1 | Techo de Packet-In: `controller_rate_limit` 200 pps en el acceso y 100 en los cores, `controller_burst_limit` 25 (mínimos de OVS: 100 y 25). `ovs_switch.sh SW --techo` lo aplica sin recrear `br0` | `comun/topo/slice/ovs_switch.sh`, `slice.env` | Aplicado el 06/12/2026 en los 4 switches; 3 controladores conectados y régimen sin cambios |
| C2 | Pruebas, ejemplos y guías con el plan v10.4 (y una IP por servidor, v10) | `probar_host.sh`, `dhcp_relay_test.py`, `ataque.py`, `EvaluadorPrueba.java`, `campus_topo_demo.py`, `test_m6.py`, `GUIA_LAB6`, `DESPLIEGUE_LAB6`, `MANUAL_PRUEBAS_R1`, `MANUAL_GENERAL` | — |
| C3 | Adaptador del IDS: sigue la rotación de `eve.json` (vaciado o reemplazo) y descarta las alertas incompletas sin detenerse (H-U5, H1); 11 pruebas | `r3-ataques-encubiertos/ids/` | Verificado el 06/12/2026 |
| — | `logout.sh` también cierra los `dhclient` lanzados a mano sobre la interfaz (H-U1); el hook lee `if_gestion` bajo la raíz de prueba (H-U6) | `r1-identidad/host/` | Verificado el 06/12/2026 |
| C4 | PostgreSQL 14 (el del slice) en vez de 16 | `slice.env`, `una_instancia.env`, `GUIA_LAB6` | — |
| C5 | ONOS con `--init` (el SIGTERM llega a ONOS: `docker stop` deja de ser una caída abrupta) y heap fijo (`ONOS_JAVA_OPTS`, `-Xmx1536m`); `cluster.sh recrear onos-N` lo aplica de a una instancia | `comun/cluster/cluster.sh`, `slice.env` | **No aplicado**: se aplica antes de una prueba de estrés (T2) |

Pruebas sin slice: `probar_unitarias.sh` 7 de 7, `banco.sh` 52/52 y `probar_host.sh` sin fallos.

## v10.5 · R5: borde de SW-C1 (16/12/2026)

| # | Cambio | Archivos |
|---|---|---|
| R5-1 | Salida a Internet: `wan0`, puerto interno 4 de br0 en SW-C1, y NAT de Linux por `ens3` (sin puentear interfaces físicas). La 190 de M8 reescribe la MAC hacia `wan0` y copia al IDS | `r5-perimetral/borde_sw_c1.sh`, `topologia_slice.json`, `gen_base_netcfg.py`, `Regimen.java`, `BaseManager.java` |
| R5-2 | Bloqueo de IP en el borde: 195 (hacia) y 220 (desde) por cada IP de la lista, solo al IDS; tope 256; coincidencia por IP de origen | `Regimen.java`, `Regla.java`, `Traductor.java`, `BaseConfig.java` |
| R5-3 | Bloqueo de dominios con RPZ en BIND | `r5-perimetral/dns/rpz.sh` |
| R5-4 | Firmas del borde (1005001, 1005002, 1005200, 1005300); trojan-activity → FIRMA_MALICIOSA → M5 | `r5-perimetral/ids/`, `instalar_ids.sh` |
| R5-5 | Listas actualizables (locales + Feodo Tracker) y reparto desde SW-C1 | `r5-perimetral/actualizar_listas.py`, `listas/` |
| R5-6 | Ruta por defecto del host por el gateway del rol al hacer login | `login.sh`, `wpa_accion.sh` |
| — | `ovs_switch.sh` y `mapear_enlaces.py` saltan los puertos internos | `comun/topo/slice/` |
| R5-7 | DNS del borde: BIND solo por IPv4 y reenvío a 8.8.8.8 (el slice no sale por IPv6); los dominios bloqueados dan NXDOMAIN sin esperar la resolución | `r5-perimetral/dns/rpz.sh` |
| P1 | Persistencia de la red de los servidores: `red_servidor.sh` instala `tel354-red-datos.timer`, que reaplica IP, rutas y ARP fijo al arrancar y cada 60 s. Hallazgo del 17/12/2026: el IDS había perdido el ARP del gateway y sus alertas no llegaban a ONOS | `comun/topo/slice/red_servidor.sh` |

Pruebas sin slice: `RegimenPrueba` con el borde y `banco.sh` 56/56 (escenario E19). Guía: [`GUIA_R5_BORDE_v10.5.md`](GUIA_R5_BORDE_v10.5.md).
