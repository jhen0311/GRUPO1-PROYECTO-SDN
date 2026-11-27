# Plan de implementación de los módulos M1 a M8

TEL354 · Grupo 01 · 23/10/2026. Documento de referencia para implementar los módulos que faltan. Resume los acuerdos vigentes; el detalle de diseño está en `r3-ataques-encubiertos/docs/LLSD_R3.md` (LLSD de R3), en el AVZ07 (LLSD de R1 y R2) y en `docs/PENDIENTES.md` (estado consolidado).

## 1. Estado de los módulos

| Módulo | App de ONOS | Requisito | Estado | Carpeta |
|---|---|---|---|---|
| tel354-api | bundle común | R3 a R5 | **Por implementar** (primero) | `comun/tel354-api/` |
| M1 · Identidad y sesiones (con el mínimo de M8) | `tel354.m1` | R1 | **Implementado y validado** (19/10); falta la versión 1.1 | `r1-identidad/onos-app-m1/` |
| M2 · Autorización | `tel354.m2` | R2, R3 | **Implementado y validado en el slice** (rama alejo, 12/11; ajustes del 13/11: falla cerrada de la regla 50, cambio de master y cookie 0x02 compartida): Tabla 1 proactiva al detectar cada switch, `policy_changed`, slow-path (DROP 150, AuthorizationDenied) y carrera (GUIA_LAB5, sección 7 quinquies) | `r2-autorizacion/onos-app-m2/` |
| M3 · Monitoreo | `tel354.m3` | R3 a R5 | **Por implementar** | `r3-ataques-encubiertos/onos-app-m3/` |
| M4a · Detección de amenazas | `tel354.m4a` | R3, R5 | **Implementado** (ventanas W₁ y W₂; entrada de alertas del IDS por su REST propia `/onos/campus-ids`, rama oshin, ajustada el 13/11); falta validarlo en el slice (GUIA_LAB6, sección 12) | `r3-ataques-encubiertos/onos-app-m4a/` |
| M4b · Detección de anomalías | `tel354.m4b` | R4 | Por diseñar (LLSD de R4) | `r4-ddos/` |
| M5 · Mitigación | `tel354.m5` | R3 a R5 | **Por implementar** (parte de R3) | `r3-ataques-encubiertos/onos-app-m5/` |
| M6 · Auditoría | — (servicio Python fuera de ONOS, **provisional**: el grupo decide si pasa a ser `tel354.m6`) | Transversal | **Implementado** (rama alejo, 12/11; ajustes del 13/11: `onos_m6` solo INSERT con el disparador de `06_m6.sql`, perfil de una instancia, duplicados solo entre instancias): lee el log de ONOS y la REST de M5, y escribe en `auth_log` por lotes; validado en el slice (GUIA_LAB5, sección 7 quinquies) | `r3-ataques-encubiertos/m6-auditoria/` |
| M7 · Programación de flujos | `tel354.base` (appId `tel354.m7`) | Transversal | **Implementado y validado en el slice** (12/11): Tabla 0 base y meters `ctl_P` al detectar cada switch (GUIA_LAB5, sección 7 ter) | `comun/onos-app-base/` |
| M8 · Conectividad | `tel354.base` (appId `tel354.m8`) y M1 | R1, R2, R5 | **Implementado y validado en el slice** (12/11): Tabla 2 fija y core; desde el 13/11, dos cores (SW-C1 y SW-C2, con tránsito por E3, destinos del plano de control y espejos al IDS; banco E16, por validar en el slice del LAB6: GUIA_LAB6, paso 20); el proxy ARP del gateway sigue en M1; el edge (R5) queda para su LLSD | `comun/onos-app-base/` |
| IDS (Suricata) y su adaptador | servicio del host (fuera de ONOS) | R3 (complemento), R5 | **Implementado** (rama oshin, 13/11): Suricata pasivo en la interfaz de datos del controlador (slice) o en la VM-IDS (piloto); `ids_adapter.py` lleva las alertas de `eve.json` a la REST de M4a; falta validarlo en el slice | `r3-ataques-encubiertos/ids/` |

**Decisión vigente para M7 y M8 (10–11/11/2026).**

1. M7 y M8 forman una sola app, `tel354.base`, con un appId por módulo: `tel354.m7` (cookie 0x01: 900, 800, 600, 10 y los meters `ctl_P`) y `tel354.m8` (cookie 0x05: Tabla 2 fija y core). La app instala el régimen al detectar cada switch (`DeviceListener` y `LinkListener`) y lo concilia de forma idempotente cada 30 s. `base_auto.py` queda para diagnóstico (`--dry-run`).
2. El rol de cada switch de acceso sale de `switch_acceso` (rol de BD `onos_m7`, solo SELECT). El core y la ruta a los servidores salen de la network config (`gen_base_netcfg.py`, desde el perfil). Sumar un pabellón es una fila: O(1) pasos manuales.
3. La Tabla 1 (permisos 100 y comunes 60, 58, 57, 55, 50, 0, con los meters `captura` y `cuarentena`) es de **M2**, como dice el LLSD (Tabla 7), y desde el 13/11 la programa la app `tel354.m2` al detectar cada switch de acceso. El puente `base_auto.py --solo-tabla1` (appId `tel354.tabla1`) queda para diagnóstico; `instalar_m2.sh --migrar` lo retira.
4. El proxy ARP del gateway virtual (regla 800) se implementa en M1 y no en M8, porque cada respuesta depende del estado de sesión (binding IP–MAC–puerto y rol) que M1 mantiene, y sus eventos (`ArpProbe`, `BindingViolation`) forman parte de `SessionEvent`. M8 conserva la conectividad que no depende de la identidad: caminos fijos de la Tabla 2, core y edge. La carga de ARP hacia el controlador queda acotada por el meter de la regla 800.
5. Orden de instalación: `api → base → m1 → m2 → m3 → m4a → m5` (para retirar, al revés). M1 declara `tel354.base` en `onos.app.requires`, y M2 declara `tel354.base` y `tel354.m1`, de modo que ONOS impone ese orden. M6, mientras sea un servicio del host, se instala aparte (`instalar_m6.sh`).

**Propuesta del 26/10 (aplicada el 11/11 en M7 y M8; falta la Tabla 1 en M2).** Para que todo el plano de control sea dinámico, reemplazar `onos_static.py` por dos apps: **M2** asume la Tabla 1 proactiva (reglas 100 y comunes) y la recalcula con `policy_changed`, y una app **M7/M8** instala el régimen base y los caminos fijos cuando ONOS detecta cada switch (`DeviceListener`), con el appId y la cookie de su módulo. `onos_static.py` quedaría solo para diagnóstico. Las reglas siguen siendo proactivas (su número no depende de los usuarios); lo que cambia es que las gestiona el controlador.

## 2. Acuerdos comunes a todos los módulos

1. **Sin tocar ONOS.** Cada módulo es una app propia (bundle OSGi empaquetado como `.oar`) que corre dentro de Karaf. Excepción provisional (13/11): M6 corre como servicio Python en el host del controlador, hasta que el grupo decida si pasa a ser una app. Solo se usa la API pública de ONOS (`org.onosproject.net.*`, `core`, `cfg`, `store.service`); nada de clases `*.impl` ni almacenes internos. Los ajustes del controlador van por `cfg set`.
2. **Servicios por inyección.** Los servicios de ONOS y los de nuestros módulos se obtienen con `@Reference`; cada módulo publica los suyos con `@Service`.
3. **Contrato en `tel354-api`.** Los eventos propios extienden `AbstractEvent` y cada servicio expone `addListener` con una implementación sobre `AbstractListenerManager`. Ningún módulo importa clases internas de otro: solo las de `tel354-api`.
4. **Cookie.** `appId (63–48) | tipo (47–40) | id (39–8) | índice (7–0)`. Tipos: 0x02 sesión (M1; con el appId de M2, índices 0–127 para el DROP 150 y 128–255 para las 110 de carrera), 0x06 contención (M5), 0x07 mitigación (M5, R4). Se retiran reglas por cookie con `getFlowEntriesById(appId)`.
5. **Hilos.** Los listeners de ONOS no se bloquean: cada app atiende sus eventos en un ejecutor propio de un solo hilo (como M1). JDBC y Flow-Mod nunca en el hilo de eventos de ONOS.
6. **Configuración.** Parámetros en network config con la clave del appId (`tel354.m4a`, `tel354.m5`…), cargados por el script de instalación. Cambiar un umbral no exige recompilar.
7. **Base de datos.** Un rol por módulo con permisos mínimos y conexión TLS (`hostssl`, `sslmode=verify-ca`): `onos_m1`, `onos_m2`, `onos_m5` (nuevo), `onos_m6`. M3 y M4a no usan la base de datos.
8. **Estructura del código.** Igual que M1: `nucleo/` (lógica sin dependencias de ONOS, probable con un banco de pruebas) y `onos/` (adaptador que conecta el núcleo con los servicios). Un `instalar_mX.sh` por app (compila, carga la network config, instala y activa).
9. **Registro para medir.** Mensajes de log con prefijo del módulo y marca de evento (`M2: AuthorizationDenied …`, `M4a: ThreatSuspected …`, `M5: ContainmentApplied …`), para que `medir_r3.py` calcule t_det y t_mit como `latencia_m1.py`.
10. **Rebote del puerto.** Solo al expirar, al revocar y al pasar a cuarentena; nunca al cerrar por límite de sesiones (corregido en el código el 23/10).

## 3. Orden de implementación

| Paso | Entregable | Prueba de aceptación |
|---|---|---|
| 0 | M1: correcciones de R1 pendientes (meter `ctl_P` en 525 y 505; cierre por enlace caído y por 60 s sin DHCP) | `dump-flows` muestra `meter:` en 525 y 505; desconectar el cable cierra la sesión (DESCONEXION) |
| 1 | `tel354-api`; M1 v1.1 con P1, P2, P3 y P5 | `nmap -sn` dentro del /12 no ve hosts; un spoof deja BindingViolation en el log |
| 2 | M2 (slow-path, DROP 150, AuthorizationDenied) | `bateria_r2.py` sigue en 100 %; aparecen reglas 150 de 8 s |
| 3 | M6 (auth_log) | Denegaciones y violaciones registradas en `auth_log` |
| 4 | M4a (ventanas W₁ y W₂) | Casos E1 a E8 publican ThreatSuspected con la métrica correcta |
| 5 | M5 en OBSERVACION, con API REST y comandos `tel354:*` | Incidentes con `nivel_calculado`; `tel354:incidentes` los lista |
| 6 | M5 en ACTIVO; M3 | E1, E3, E9 a E11 con sus reglas, renovaciones y vencimientos |
| 7 | M1: revocación y paso forzado (P6) y reautenticación tras el rebote (P8) | E6 y E12 terminan en la VLAN 999 |
| 8 | Regresión y medición | R1 y R2 sin cambios (`evidencias_r1r2.sh`); Tabla 26 del LLSD completa con `medir_r3.py` |

## 4. Ficha de cada módulo pendiente

### 4.1. tel354-api (bundle común)

- **Qué es:** un bundle sin lógica, solo interfaces y clases de eventos. Lo importan todas las apps de R3.
- **Contenido:**
  - Eventos: `SessionEvent` (SESSION_READY, SESSION_CLOSED, AUTH_FAILED, BINDING_VIOLATION, ARP_PROBE), `AuthorizationEvent` (AUTHORIZATION_DENIED), `ThreatEvent` (THREAT_SUSPECTED, actualización), `CounterEvent` (COUNTER_DELTA), `IncidentEvent` (CONTAINMENT_APPLIED, CONTAINMENT_LIFTED, QUARANTINE_CONFIRMED).
  - Servicios: `SessionService`, `AuthorizationService`, `ThreatService`, `CounterService`, `MitigationReserveService`, `IncidentService`, `IncidentAdminService` (LLSD, Tabla 8).
  - Tipos de apoyo: `SesionInfo`, `Motivo`, `Modo`, `Filtro`, `Requisito`.
- **Empaquetado:** `packaging=bundle` con `Export-Package: pe.edu.pucp.tel354.api.*`. Se instala antes que las apps (`bundle:install` o como dependencia en el `.oar` de cada app).

### 4.2. M1 v1.1 (cambios sobre la app existente)

| Cambio | Qué se hace | Servicio de ONOS |
|---|---|---|
| P1 | Proxy ARP responde solo por el gateway 10.‹b›.0.1; cualquier otra consulta publica ArpProbe sin responder | PacketService |
| P2 | Packet-In IPv4 sin VLAN que no es DHCP (regla 505) con sesión ACTIVA → BindingViolation (IP) | PacketService |
| P3 | ARP con emisor distinto de la IP de la sesión → BindingViolation (ARP); marca `inequivoca` si suplanta gateway, servidor o plano de control | PacketService |
| P5 | Implementar `SessionService` y publicar SessionReady/SessionClosed/AuthFailed | — |
| P6 | `revocar(id, motivo, solicitante)` y `aplicarCuarentena(usuario, incidente)` con `lease4-del` en Kea (Control Agent) y rebote del puerto | DeviceAdminService |
| P8 | Al rehabilitar el puerto, Packet-Out de EAP-Request/Identity (reintentos cada 30 s, hasta 3); en `login.sh`, acción de `wpa_cli -a` que reinicia dhclient al completar 802.1X | PacketService |
| R1 pendiente | Meter `ctl_P` en las reglas 525 y 505; cierre por PORT_UPDATED (enlace caído) y por 60 s sin DHCP en AUTENTICADA | MeterService, DeviceService |

### 4.3. M2 · slow-path de la regla 55

- **Servicios de ONOS:** PacketService (procesador para IPv4 **con** VLAN de un puerto de acceso), FlowRuleService.
- **Usa:** `SessionService.getSessionByIp` (M1). Matriz en caché desde `v_permiso_efectivo` y `v_acceso_curso` (rol `onos_m2`, solo lectura).
- **Lógica:** sesión válida → si la matriz permite el acceso, reinstala el permiso y hace Packet-Out (carrera con un cambio de política); si no, instala DROP 150 (cuádrupla, hard = 8 s, cookie M2 | 0x02 | sesion.id | contador) y publica AuthorizationDenied.
- **Ciclo de vida:** con SessionClosed retira por cookie los DROP 150 de esa sesión.
- **Implementa:** `AuthorizationService`.
- **Tabla 1 proactiva (hecho, 13/11):** reglas 100 y comunes al detectar cada switch de acceso, con `policy_changed`. Falla cerrada: la 50 (salida) solo se instala cuando las 55 y la 57 ya están en el switch.
- **Carrera por curso:** si la matriz permite el acceso por una inscripción posterior al inicio de la sesión, M2 instala una 110 con su cookie (0x02, índices 128–255) en lugar de denegar; se retira con la sesión o si la inscripción desaparece.

### 4.4. M3 · lectura de contadores

- **Servicios de ONOS:** FlowRuleService (`getFlowEntries(deviceId)`, estadísticas que ONOS ya sondea cada 5 s; comprobar `flowPollFrequency`).
- **Implementa:** `CounterService` (`vigilar`, `dejarDeVigilar`).
- **Lógica:** cada 5 s compara `packets()` de cada regla vigilada con la lectura anterior; si aumentó, publica CounterDelta.
- **Uso en R3:** M5 le pide vigilar la regla 301 de cada sesión en N2 para renovar la contención. M4b lo reutilizará en R4.

### 4.5. M4a · ventanas deslizantes

- **Servicios de ONOS:** `CoreService` y `NetworkConfigRegistry`; recurso REST propio para IdsAlert (`POST /onos/campus-ids/v1/alertas`, hecho el 13/11).
- **Alertas del IDS:** traduce firma o categoría de Suricata a tipo de ataque (`ids.firmas`, `ids.categorias` en `r3-netcfg.json`), atribuye la alerta a la sesión de la IP de origen y publica una sospecha con métrica `IDS` (ventana `ids.ventanaSeg`, 60 s). Escribe `M4a: IdsAlert …` en el log, que M6 registra como `IDS_ALERTA`.
- **Consume:** AuthorizationDenied (M2), BindingViolation y ArpProbe (M1), SessionClosed (M1).
- **Estructuras en memoria:** `destinos[s]`, `puertos[s][d]`, `eventos[s]`, `origenes[d]`, cada elemento con su última marca de tiempo; purga perezosa y limpieza cada 60 s. Topes: 24 destinos, 30 puertos por destino, 30 eventos, θ_F orígenes.
- **Métricas:** P, D en W₁ = 10 s y W₂ = 600 s; N y F en W₂. Umbrales 10/30, 8/24, —/30, —/5 (3 en la maqueta), por network config.
- **Publica:** ThreatSuspected (y actualizaciones sin repetir la misma alarma durante una ventana). BindingViolation se reenvía de inmediato como SUPLANTACION.
- **Implementa:** `ThreatService`.

### 4.6. M5 · evaluación, contención y confirmación

- **Servicios de ONOS:** FlowRuleService, MeterService (meter `contencion` de 1 Mbps por switch, creado en la primera N2), framework REST (`AbstractWebResource`, contexto `/onos/campus`) y consola Karaf (`AbstractShellCommand`, ámbito `tel354`).
- **Consume:** ThreatSuspected (M4a), CounterDelta (M3), SessionReady y SessionClosed (M1).
- **Lógica:** tipo de ataque → nivel (Bajo, Intermedio, Fuerte); criticidad del destino por prefijo; matriz → N0, N1 o N2; reincidencia en 24 h sube un nivel; inserta el incidente (`INSERT … RETURNING id`), reserva entradas e instala las reglas 300–302 con cookie M5 | 0x06 | incidente.id | índice. Modos ACTIVO y OBSERVACION.
- **Implementa:** `MitigationReserveService` (96 entradas por switch, compartida con R4), `IncidentService`, `IncidentAdminService` (listar, detalle, confirmar, descartar, modo).
- **API REST:** `GET /onos/campus/v1/incidentes`, `GET …/incidentes/{id}`, `POST …/incidentes/{id}/confirmar`, `POST …/incidentes/{id}/descartar`, `PUT …/r3/modo`.
- **Comandos:** `tel354:incidentes`, `tel354:incidente`, `tel354:incidente-confirmar`, `tel354:incidente-descartar`, `tel354:r3-modo`, `tel354:reserva`.
- **Base de datos:** rol nuevo `onos_m5` (LLSD, sección 6.2) en un script `comun/db/05_r3.sql`.

### 4.7. M6 · auditoría

- **Servicios de ONOS:** solo `CoreService`.
- **Consume:** todos los eventos de R3 y las operaciones de `IncidentAdminService`.
- **Lógica:** inserta en `auth_log` (rol `onos_m6`, solo INSERT) en lotes cada 1 s o cada 100 filas, desde su propio ejecutor; si la base de datos falla, retiene hasta 10 000 filas.
- **Implementación provisional (13/11):** servicio Python fuera de ONOS (`r3-ataques-encubiertos/m6-auditoria/`) que lee el log de las instancias (marcas del acuerdo 9) y la REST de M5. Mantiene el rol `onos_m6` con solo INSERT: `usuario_id` y `dispositivo_id` los completa el disparador `auth_log_referencias` de `comun/db/06_m6.sql`.

## 5. Estructura prevista del repositorio

```
comun/
  tel354-api/            bundle común (pom.xml, src/main/java/pe/edu/pucp/tel354/api/)
  db/05_r3.sql           rol onos_m5 e índice de reincidencia
r1-identidad/onos-app-m1/  M1 v1.1 (mismo proyecto)
r2-autorizacion/onos-app-m2/  M2 (slow-path; Tabla 1 proactiva según la propuesta)
r3-ataques-encubiertos/
  onos-app-m3/  onos-app-m4a/  onos-app-m5/  onos-app-m6/
  config/r3-netcfg.json  umbrales de M4a y parámetros de M5
  tests/medir_r3.py      t_det y t_mit desde el log de ONOS
  tests/casos_r3.md      comandos de los casos E1 a E14
  instalar_r3.sh         compila e instala tel354-api y las apps en orden
```

## 6. Compilación e instalación

En la Mininet-VM, como root (`root@mininet-vm:~/tel354-campus-sdn#`), con ONOS en marcha, ejecutar:

```bash
bash r1-identidad/onos-app-m1/instalar_m1.sh
bash r2-autorizacion/onos-app-m2/instalar_m2.sh
bash r3-ataques-encubiertos/instalar_r3.sh
```

`instalar_r3.sh` seguirá el patrón de `instalar_m1.sh`: compila `tel354-api` y cada app con Maven, carga `r3-netcfg.json`, instala y activa en este orden: tel354-api, M6, M4a, M3 y M5. M2 tiene su propio `instalar_m2.sh` en `r2-autorizacion/` y depende de `tel354-api`.

En la consola de ONOS (`onos>`), para verificar, ejecutar:

```
apps -a -s | grep tel354
bundle:list | grep tel354
```

## 7. Verificación

1. **Regresión de R1 y R2:** `scripts/evidencias_r1r2.sh` debe dar el mismo conteo de flows (42/35/31 o el que corresponda a las sesiones activas), precisión y alcance del 100 % y la misma latencia.
2. **Casos de R3:** E1 a E14 del LLSD (Tabla 25), primero con M5 en OBSERVACION y luego en ACTIVO.
3. **Medición:** `medir_r3.py` para t_det y t_mit, conteo de reglas 300–302 frente a e(N1) = 1 y e(N2) = 4, falsos positivos en E13 y trazabilidad en `auth_log`. Los resultados se registran en la Tabla 26 del LLSD de R3.

## 8. Fuera de esta etapa

- M4b y las partes de M5 para R4 (limitación 910 y 120) y R5 (bloqueos del edge): según sus LLSD.
- Adaptador del IDS Suricata (`eve.json` → API REST de M4a): implementado el 13/11 (`r3-ataques-encubiertos/ids/`).
- Edge de R5 en M8: según el LLSD de R5.
- Clúster de ONOS: las ventanas de M4a viven en memoria de una instancia (LLSD, sección 11).
