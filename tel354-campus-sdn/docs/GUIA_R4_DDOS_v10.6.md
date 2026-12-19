# Guía R4 · DDoS de fuerza bruta en la intranet: M4b (v10.6 y v10.6.1)

**Fecha:** 17/12/2026 · **Código:** `tel354-campus-sdn-v10.6.zip` (rama `r4-ddos`, sobre la v10.5 de R5 ya desplegada: commit `6911b41` del repositorio) · **Actualizada:** 18/12/2026 con la v10.6.1 (sección 10)

## 0. Qué se logra

R4 pide **detectar y mitigar ataques DDoS de fuerza bruta en la intranet, en los que el tráfico hacia un servidor o nodo se dispara**. La v10.6 agrega una sola app, M4b (`tel354.m4b`), que ocupa las piezas que el diseño ya reservaba: la prioridad 120 de la Tabla 1 del acceso, la cookie 0x07 y la columna R4 de la reserva de mitigación. No se cambia ninguna app existente ni nada de lo que agregó R5.

```
servidor 10.200.x.y ◄── SW-C2: regla 200 de M8 (su contador = tasa hacia la víctima) ── [350: límite agregado]
                              ▲
SW-A1 / SW-A2: regla 520 de cada sesión (su contador = tasa del origen)
               Tabla 1: [120: copia del permiso, origen/32 → víctima/32, meter L_o] > 110 / 100 / 60
```

| Criterio de R4 | Pieza | Dónde |
|---|---|---|
| Detectar el disparo de tráfico hacia un servidor | Contador de la regla 200 que entrega al servidor; alarma con θ = max(θ0, μ + 3σ) en pps o Mb/s durante 2 muestras | M4b en la master de SW-C2 (onos-3) |
| Identificar a los atacantes | Contador de la regla 520 de cada sesión: orígenes sobre r_o mientras hay alarma | M4b en la master de cada switch de acceso |
| Mitigar por origen | Regla 120 con meter de L_o = 1 000 pps por par (origen, servidor) | SW-A1 / SW-A2 |
| Resistir un ataque distribuido | Regla 350 con meter agregado de L_v = 4 000 pps hacia el servidor | SW-C2 |
| Recuperarse rápido | Liberación automática: 350 tras 3 muestras de calma; 120 cuando su origen se calma o por `idle_timeout` | M4b y el propio switch |
| Proteger el controlador | El tráfico permitido no sube a ONOS; M4b solo lee contadores que ONOS ya sondea | Diseño (sin cambios) |

*Tabla 1. Qué cubre cada pieza*

**¿Limitar por IP o por MAC?** (pregunta del enunciado). Por IP: la regla 520 de M1 ata la IP a la MAC y al puerto del host, y la 505 envía al controlador toda IP distinta, así que desde el acceso la IP de origen no se puede falsificar. Limitar por MAC no agrega nada y no serviría en el core. **¿Cómo resistir?** En dos escalones: primero en el borde del atacante (120), para que el exceso no cruce los enlaces del core; si no hay un origen dominante, en el core hacia el servidor (350). El tráfico que la política no permite ya lo descarta R2 (DROP 150 con el meter `captura` de 50 pps hacia el controlador). **¿Recuperarse rápido?** Las reglas se retiran solas al terminar el ataque y la línea base no aprende del ataque, así que el umbral queda igual que antes. Desde la v10.6.1 tampoco aprende una subida en rampa (sección 10).

**La regla 120 no abre nada.** Es una copia del permiso que ya lleva al origen hacia el servidor (60 DNS, 100 por rol o 110 por curso), reducida a origen/32 y servidor/32, con el meter delante. Deja pasar exactamente lo mismo que el permiso, con tope de tasa. Si M2 o M1 retiran el permiso, M4b retira la copia en el ciclo siguiente.

**Antes de empezar**
- Hacer primero las fases 1 a 6 de la guía de R5 (o tenerlas hechas). M4b no depende de ellas, pero así las dos guías parten del mismo estado.
- Calcular ~20 min para el despliegue (fases 1 a 4) y ~60 min para las pruebas.
- El código ya pasó aquí la prueba del núcleo (`probar_m4b.sh`, 56 de 56 verificaciones en la v10.6; 66 de 66 en la v10.6.1) y un banco de simulación del adaptador con contadores y reloj virtuales (38 de 38: un origen, ataque distribuido, volumétrico al DNS, idle, cierre de sesión, permiso retirado, liberación manual, modo observación y reinicio). La compilación con Maven contra ONOS 2.7.0 la hace `instalar_r4.sh` en VM-CLUSTER.

### 0.1 Convivencia con R5

| Recurso | R5 (v10.5) | R4 (v10.6) | Por qué no chocan |
|---|---|---|---|
| Apps de ONOS | Cambia y reinstala `tel354.base`; reinstala M1, M2, M3, M4a y M5 | App nueva `tel354.m4b`; solo requiere `tel354.api` | Reinstalar base, M1 o M5 no retira a M4b; los vuelve a tomar en caliente |
| Switches y reglas | SW-C1: puerto 4 (`wan0`), espejo 5, reglas 190, 195 y 220 | SW-A1/SW-A2: Tabla 1, prioridad 120. SW-C2: prioridad 350, solo hacia 10.200.x.y/32 | Otros switches y otras prioridades. La 350 solo se instala en el core cuya 200 reescribe la MAC del servidor (SW-C2); nunca en SW-C1 |
| Cookies y meters | appId de tel354.m8 | appId propio de tel354.m4b, tipo 0x07 | Cada app concilia solo lo suyo (base, M2 y M5 filtran por su appId) |
| Network config | `tel354.base` (lista de bloqueo, `actualizar_listas.py`) | `tel354.m4b` / `r4` | Sujetos distintos: un POST no pisa al otro |
| IDS | Agrega `r5.rules` (sids 1005xxx) | No toca el IDS | Las pruebas de R4 evitan el puerto 22 y los POST HTTP (sids 1000001 y 1000002 de R3) |
| Modo de M5 | R5-02 y R5-07 lo ponen en OBSERVACION | Las pruebas R4-02 a R4-07 también | **No probar R4 y R5 a la vez.** Al terminar, dejar M5 en ACTIVO |
| Cuentas de prueba | alumno01, alumno05, alumno10, jp05 | alumno11 a alumno14 | Así los incidentes de una prueba no cuentan como reincidencia en la otra (aviso H7) |
| Archivos | `r5-perimetral/*`, base, topología, `login.sh`… | `r4-ddos/*` y esta guía; una fila en `README.md` y en `docs/README.md` | Ningún archivo de la v10.5 cambia de contenido salvo esas dos filas |
| Fase 1 de R5 | Copia el zip y mueve el repositorio a `.anterior` en cada VM | Solo extrae `r4-ddos/` y esta guía | Si se repite la fase 1 de R5 con el zip v10.5, repetir la fase 1 de esta guía (M4b sigue activo en ONOS) |

*Tabla 2. Recursos compartidos con R5*

---

## 1. Copiar la v10.6 a las VMs

En la terminal de tu PC (PowerShell, con la VPN activa), desde la carpeta del zip, ejecutar:

```powershell
scp tel354-campus-sdn-v10.6.zip ubuntu@10.20.11.50:
```

En `root@sw-c1:~#` (después de `sudo -i`), ejecutar. Extrae solo lo de R4 en el repositorio que ya tiene cada VM, sin mover ni pisar lo de la v10.5:

```bash
ZIP=/home/ubuntu/tel354-campus-sdn-v10.6.zip
cat > /root/extraer_r4.py <<'FIN'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
for n in z.namelist():
    if n.startswith(("tel354-campus-sdn/r4-ddos/", "tel354-campus-sdn/docs/GUIA_R4")):
        z.extract(n, "/root")
FIN
python3 /root/extraer_r4.py "$ZIP" && echo "sw-c1 listo"
for vm in vm-cluster sw-c2 ubuntu-1 kali-1 ubuntu-2 kali-2; do
  scp -q "$ZIP" /root/extraer_r4.py root@$vm:/root/ && \
    ssh root@$vm "python3 /root/extraer_r4.py /root/$(basename $ZIP) && echo $vm listo"
done
```

Resultado esperado: `sw-c1 listo` y una línea `listo` por VM. Ninguna otra VM ni ningún otro archivo cambia.

---

## 2. VM-CLUSTER: instalar M4b

En `root@vm-cluster:~/tel354-campus-sdn#` ejecutar:

```bash
onos-cli 1 "cfg get org.onosproject.provider.of.flow.impl.OpenFlowRuleProvider flowPollFrequency"
bash r4-ddos/instalar_r4.sh
onos-cli 1 "apps -s -a" | grep tel354
```

Resultado esperado:
- `flowPollFrequency` = 5. Si es mayor, la detección tarda más (sección 8); no se cambia en esta guía.
- `Resultado: 66 de 66 verificaciones pasan` (56 en la v10.6), `cargada` e `instalada y activa`.
- Siete apps `ACTIVE`: tel354.base, m1, m2, m3, m4a, m5 y **m4b**.

**Captura R4-G01:** la salida de `instalar_r4.sh` y `apps -s -a`.

---

## 3. Comprobar M4b en el clúster y en los switches

Esperar unos 40 s (6 muestras de calentamiento de la línea base). En `root@vm-cluster:~/tel354-campus-sdn#` ejecutar:

```bash
onos-cli todos tel354:r4
onos-cli 1 tel354:reserva
```

Resultado esperado:
- En **onos-3** (master de SW-C2), la tabla de víctimas con las IP de los servidores (10.200.0.5, .13, .14, 10.200.1.10, 10.200.2.10, 10.200.3.x…), fase `NORMAL`, `n` ≥ 6 y θ = 6 000 pps / 30 Mb/s. onos-1 y onos-2 dicen que no son master del core.
- `Alarmas del clúster: (ninguna)` y `Reglas de R4 en el clúster: (ninguna)`.
- En `tel354:reserva`, la columna R4 en 0.

En `root@sw-a1:~#` y en `root@sw-c2:~#` ejecutar:

```bash
ovs-ofctl -O OpenFlow13 dump-meters br0 | grep -c pktps
ovs-ofctl -O OpenFlow13 dump-flows br0 | grep -cE "priority=(120|350)"
```

Resultado esperado: en SW-A1, los meters de M7 y M2 más **2** de M4b (pool listo para no esperar al switch durante un ataque); en SW-C2, **1** de M4b. Reglas 120/350: 0. En `tel354:base`, SW-C1 y SW-C2 siguen con sus cifras de la guía de R5 (base solo cuenta sus reglas).

**Captura R4-G02:** `tel354:r4` de onos-3 y los dos conteos.

---

## 4. Plan de pruebas de R4

Formato igual al de R1 a R3 y R5: procedimiento, resultado esperado, métricas y PASS.

**Condiciones comunes**
- Sesión ACTIVA en los hosts que participan, con las cuentas **alumno11** (kali-1), **alumno12** (ubuntu-1), **alumno13** (kali-2) y **alumno14** (ubuntu-2), clave `Alumno2026!`. Anotar cuál se usó.
- M5 en OBSERVACION de R4-02 a R4-07 (`onos-cli 1 tel354:r3-modo OBSERVACION`): se mide solo R4, sin la contención de R3. Al terminar, `tel354:r3-modo ACTIVO`.
- **Carga de prueba.** La genera el grupo con la herramienta que ya usa en las Kali para las pruebas de R3, a la tasa, protocolo, puerto y duración que indica cada caso, y siempre con la IP propia del host (una IP falsa la descarta la 505 antes de llegar al servidor). La tasa real se anota con `pruebas_r4.py ritmo` en el mismo host. No usar el puerto 22 ni peticiones POST (dispararían las firmas de R3) y no superar lo indicado: el slice es compartido.
- Durante cada caso, en paralelo: en ubuntu-2, `python3 r4-ddos/pruebas/pruebas_r4.py servicio -t 120 --csv r4-0X.csv` (servicio visto por un usuario legítimo), y en `root@sw-c2:~/tel354-campus-sdn#`, `python3 r4-ddos/pruebas/pruebas_r4.py puerto --puerto-of 6 -t 120` (lo que se entrega a S-RECURSOS; puerto 4 para S-SERVICIOS).
- Hora de inicio y fin de la carga: el primer y el último segundo en que `pruebas_r4.py puerto` (en SW-C2) muestra el salto de tasa. No usar la hora de kali-1: su reloj no está sincronizado (informe de R5, sección 5). SW-C2 y VM-CLUSTER deben tener `System clock synchronized: yes` en `timedatectl`.
- Eventos de M4b: `docker logs onos-3 2>&1 | grep "M4b:" | tail` (víctima) y `docker logs onos-2 2>&1 | grep "M4b:" | tail` (orígenes de SW-A1), o `onos-cli todos tel354:r4 -e 30`.

### R4-01 · Falsos positivos con tráfico legítimo

| | |
|---|---|
| **Procedimiento** | M5 y M4b en ACTIVO. En los cuatro hosts a la vez: `pruebas_r4.py servicio -t 600` (≈ 2 peticiones/s cada uno a S-RECURSOS:443) y, en ubuntu-1, una descarga del Campus Virtual cada 10 s. Al final, `onos-cli todos tel354:r4 -e 50` |
| **Esperado** | Ninguna alarma (`DdosDetectado`), ninguna regla 120/350, disponibilidad 100 % en los cuatro hosts |
| **Métricas** | Tasa de falsos positivos = alarmas / muestras evaluadas (600 s / 5 s = 120 muestras por servidor). Meta: 0 % |

### R4-02 · Impacto sin mitigación (referencia)

| | |
|---|---|
| **Prerrequisito** | `onos-cli 1 tel354:r4-modo OBSERVACION` |
| **Procedimiento** | Desde kali-1: carga TCP (solo SYN) hacia 10.200.1.10:443 a ≈ 20 000 pps durante 60 s. Medición en paralelo (condiciones comunes) |
| **Esperado** | M4b registra `DdosDetectado` para 10.200.1.10 y `LimiteOrigen (OBSERVACION, no se instala)` para kali-1, pero no instala reglas. `puerto` muestra lo entregado ≈ lo ofrecido. `servicio` muestra la degradación que alcance a producir la carga |
| **Métricas** | Tiempo de detección, entregado al servidor (pps), disponibilidad y p95 del servicio durante la carga: son la referencia de R4-03 |
| **Al terminar** | `tel354:r4-modo ACTIVO` y esperar 30 s |

### R4-03 · Un origen dominante: límite en el acceso

| | |
|---|---|
| **Procedimiento** | La misma carga de R4-02, con M4b en ACTIVO. Durante la carga, en `root@sw-a1:~#`: `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep priority=120` y `ovs-ofctl -O OpenFlow13 dump-meters br0`. Después de la carga, seguir midiendo 60 s |
| **Esperado** | `DdosDetectado` (onos-3) → `LimiteOrigen` y `LimiteOrigenInstalado … t_mit = X ms` (onos-2). En SW-A1, dos reglas 120 con `nw_src` = kali-1 y `nw_dst=10.200.1.10` (tcp 443 y 8443, las copias de los permisos del rol) y `meter:N`; su `n_packets` crece con lo ofrecido. `puerto` baja a ≈ 1 000 pps. Ninguna regla para ubuntu-1. Sin 350 (`DdosFinalizado` tras 3 muestras). Al parar la carga, `LimiteOrigenRetirado … origen en calma` y las 120 desaparecen |
| **Métricas** | t_det = hora del `DdosDetectado` − inicio de la carga (según `puerto` en SW-C2). t_mit = el valor del log (alarma → reglas confirmadas por el switch). Entregado durante la mitigación (pps). Disponibilidad y p95 frente a R4-02. Recuperación = fin de la carga → retiro de las 120 |

### R4-04 · Volumétrico por ancho de banda hacia el DNS

| | |
|---|---|
| **Procedimiento** | Desde kali-2: carga UDP hacia 10.200.0.14:53 con paquetes de ≈ 1 200 B a ≈ 4 000 pps (≈ 39 Mb/s) durante 40 s. `puerto --puerto-of 4` en SW-C2 y, en ubuntu-2, `dig +short @10.200.0.14 paideia.campus.pucp.edu.pe` cada pocos segundos |
| **Cuidado** | Desde la v10.5, BIND reenvía a 8.8.8.8 lo que no es del campus. La carga no debe ser consultas DNS válidas a nombres externos (saldrían a Internet): usar paquetes UDP sin formato de consulta o consultas a nombres del campus |
| **Esperado** | Alarma por Mb/s (θ0 = 30 Mb/s) aunque los pps estén bajo θ0. En SW-A2, una regla 120 copia de la 60: `nw_src` = kali-2, `nw_dst=10.200.0.14`, `udp`, `tp_dst=53`, meter de 1 000 pps (≈ 9,8 Mb/s). Las consultas de ubuntu-2 siguen respondiendo |
| **Métricas** | t_det, t_mit, Mb/s entregados antes y después del límite |

### R4-05 · Ataque distribuido: límite agregado en el core

| | |
|---|---|
| **Procedimiento** | Los cuatro hosts a la vez, cada uno con carga TCP (solo SYN) hacia 10.200.1.10:443 a ≈ 2 000 pps (bajo r_o = 2 500), 60 s: ≈ 8 000 pps en total. El servicio se mide desde un quinto punto si lo hay; si no, desde ubuntu-2 en una segunda terminal. En `root@sw-c2:~#`: `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep priority=350` |
| **Esperado** | `DdosDetectado` y, como ningún origen supera r_o, ninguna 120. Tras 2 muestras más, `DdosEscalado … ataque distribuido` y `LimiteVictimaInstalado`: en SW-C2 una 350 `nw_dst=10.200.1.10` con `meter:N` y las mismas acciones de la 200 (MAC del servidor, salida 6 y copia al IDS por 8). `puerto` ≤ 4 000 pps. Al parar, `LimiteVictimaRetirado (fin del ataque)` tras 3 muestras |
| **Métricas** | t_esc = hora de `LimiteVictimaInstalado` − inicio. Entregado (≤ L_v). Recuperación = fin de la carga → retiro de la 350 |

### R4-06 · Liberación manual y estado de la reserva

| | |
|---|---|
| **Procedimiento** | Repetir R4-03 y, con la 120 puesta: `onos-cli 1 tel354:reserva`, luego `onos-cli 1 tel354:r4-liberar <IP de kali-1>` y otra vez `tel354:reserva`. Parar la carga |
| **Esperado** | Antes: R4 = 2 en SW-A1. `R4: 2 reglas retiradas`. Si la carga sigue, M4b vuelve a detectar y limitar en ≈ 2 muestras (la detección empieza de nuevo). Al final, R4 = 0 en todos los switches |
| **Métricas** | Entradas de R4 por switch frente a la reserva M = 96 compartida con R3 |

### R4-07 · Escalabilidad de eventos y consumo de recursos

| | |
|---|---|
| **Procedimiento** | Repetir R4-03 con 5 000, 20 000 y, si el slice lo admite sin degradar a otros grupos, 50 000 pps. En cada una: en VM-CLUSTER `docker stats --no-stream onos-1 onos-2 onos-3` y `onos-cli 3 tel354:r4 \| head -1` (duración del último ciclo de M4b); en SW-A1 y SW-C2 `top -b -n 3 -d 2 \| grep ovs-vswitchd`; en el IDS `top -b -n 3 -d 2 -p $(pidof suricata) \| grep suricata` |
| **Esperado** | El ciclo de M4b y la CPU de ONOS no crecen con la tasa: el tráfico permitido no genera Packet-In y M4b lee un número fijo de contadores por ciclo. La carga recae en OVS (que descarta en el meter) y, antes del límite, en el IDS por la copia del core |
| **Métricas** | Solicitudes maliciosas por segundo procesadas sin degradar el servicio, CPU de ONOS/OVS/Suricata, duración del ciclo de M4b |

### R4-08 · Convivencia con R3 y R5

| | |
|---|---|
| **Procedimiento** | M5 en ACTIVO. `onos-cli todos tel354:base`; en ubuntu-1, `python3 r5-perimetral/pruebas/pruebas_r5.py salida -n 20`; `ovs-ofctl -O OpenFlow13 dump-flows br0 \| grep -cE "priority=(120\|350)"` en SW-C1 |
| **Esperado** | Las cifras de `tel354:base` de la guía de R5 sin cambios; 20/20 hacia Internet; 0 reglas de R4 en SW-C1 |

**Capturas:** «Captura R4-0X-n.» por caso, con el mismo formato del informe.

---

## 5. Análisis cuantitativo (para el informe)

Variables: T periodo de lectura (5 s), T_s antigüedad de las estadísticas de ONOS (≤ flowPollFrequency), c, e, q muestras de alarma, escalamiento y calma (2, 2, 3), r_o umbral por origen, L_o y L_v meters por origen y agregado, M reserva por switch (96).

| Magnitud | Expresión | Valor |
|---|---|---|
| Umbral de la víctima | θ = max(θ0, μ + kσ), μ y σ con EWMA (α = 0,2; Finch, 2009) sobre muestras sin alarma | θ0 = 6 000 pps / 30 Mb/s; con tráfico normal manda θ0 |
| Falsos positivos por muestra | Cantelli: P(X ≥ μ + kσ) ≤ 1/(1 + k²) | k = 3: ≤ 10 % por muestra; con c = 2 seguidas, ≈ 1 % si son independientes; el piso θ0 lo baja más. Medido en R4-01 |
| Ataque mínimo detectable | r_at > θ − μ | ≈ 6 000 pps o 30 Mb/s sobre la línea base |
| Tiempo de detección | t_det ≈ c·T + T_s | 10 s típico, ≤ 15 s. Medido en R4-03 y R4-04 |
| Tiempo de mitigación | t_mit = publicación de la alarma + reglas confirmadas (meter ya creado en el pool) | Del orden de cientos de ms. Medido en R4-03 (log de M4b) |
| Escalamiento | t_esc ≈ t_det + e·T | ≈ 20 s. Medido en R4-05 |
| Tasa que llega a la víctima | R_v ≤ min(L_v, Σᵢ min(rᵢ, L_o) + legítimo) | Un origen: ≈ 1 000 pps; distribuido: ≤ 4 000 pps |
| Ancho de banda por origen limitado | ≤ L_o · MTU · 8 | 1 000 pps ≈ 12 Mb/s |
| Recuperación | 350: q·T; 120: q·T si el origen baja de r_o, o `idleSeg` si deja de enviar | 15 s y 15–30 s. Medido en R4-03 y R4-05 |
| Reglas en el acceso | e_R4 = Σ pares limitados × permisos copiados; e_R3 + e_R4 ≤ M | Slice: 2 por atacante (443 y 8443); con M = 96, hasta 48 atacantes por switch si R3 no usa la reserva |
| Reglas en el core | N_core + V_esc (una 350 por víctima escalada, ≤ D_c) | SW-C2: 33 + ≤ 9 (una por IP de servidor) |
| Meters | 2 por switch de acceso (pool) + 1 por par; 1 en el core + 1 por víctima escalada | Medido en R4-03 y R4-05 (`dump-meters`) |
| Costo en el controlador | Por ciclo, O(F) entradas leídas del almacén de ONOS; ningún Packet-In por paquete del ataque | Independiente de la tasa del ataque. Medido en R4-07 |
| Eventos entre instancias | ≤ V_alarma escrituras del mapa del clúster por periodo | 1 por víctima en alarma cada 5 s |

*Tabla 3. Métricas de R4*

**Por qué así y no de otra forma.** M4b lee directamente los contadores (la misma técnica de M3) en vez de suscribirse a CounterDelta, porque necesita también las muestras sin aumento (para la calma y la línea base) y descubrir en cada ciclo qué reglas medir. La alarma la decide la tasa hacia el servidor y no la de cada usuario: un usuario que sube mucho a Internet no es un problema de R4. La atribución por la regla 520 puede equivocarse si un usuario envía mucho a otro destino mientras hay una alarma: su copia 120 solo afecta al tráfico hacia la víctima, y si en 3 muestras no llega a r_o, M4b la retira y la registra como `FalsoPositivoOrigen` (métrica de R4-01 a R4-05).

---

## 6. Parámetros

En `r4-ddos/config/r4-netcfg.json`; se cambian sin recompilar con `curl -u onos:rocks -X POST -H "Content-Type: application/json" http://192.168.200.11:8181/onos/v1/network/configuration -d @r4-ddos/config/r4-netcfg.json` desde VM-CLUSTER. El modo se cambia con `tel354:r4-modo` (es del clúster; la network config solo da el valor inicial).

| Parámetro | Valor | Qué controla |
|---|---|---|
| `victimaPps`, `victimaMbps` | 6 000, 30 | θ0: piso del umbral de cada servidor |
| `k`, `alfa`, `muestrasMinimas` | 3, 0,2, 6 | Línea base EWMA y calentamiento |
| `muestrasAlarma`, `muestrasEscalar`, `muestrasCalma` | 2, 2, 3 | c, e y q |
| `origenPps`, `origenMbps` | 2 500, 10 | r_o: tasa de una sesión para limitarla |
| `limiteOrigenPps`, `limiteVictimaPps` | 1 000, 4 000 | L_o y L_v |
| `aprendizajeMax`, `techo` | 0,5, 1,5 | γ y β (v10.6.1): la línea base solo aprende una muestra x ≤ max(μ + kσ, γ·θ0), y θ ≤ β·θ0. Con −1 y 0 se vuelve al comportamiento de la v10.6 |
| `idleSeg` | 30 | `idle_timeout` de las 120 |
| `protegidos` | 10.200.0.0/16 | Servidores que se vigilan |

*Tabla 4. Parámetros de M4b*

---

## 7. Volver atrás

| Dónde | Comando |
|---|---|
| VM-CLUSTER | `onos-cli 1 tel354:r4-liberar todo` (retira los límites y conserva la app) |
| VM-CLUSTER | `bash r4-ddos/instalar_r4.sh --desinstalar` (retira la app, sus reglas, sus meters y su parte de la reserva) |
| VM-CLUSTER | `curl -u onos:rocks -X DELETE http://192.168.200.11:8181/onos/v1/network/configuration/apps/tel354.m4b` |
| VMs | `rm -rf /root/tel354-campus-sdn/r4-ddos /root/tel354-campus-sdn/docs/GUIA_R4_DDOS_v10.6.md` |

*Tabla 5. Vuelta a la v10.5*

Nada de esto toca lo de R5.

## 8. Después de reiniciar

- **Una instancia o el clúster:** ONOS reactiva M4b. La nueva master de cada switch adopta las 120 y 350 que encuentre y las alarmas publicadas (`LimiteOrigenAdoptado`, `AlarmaAdoptada`), y las libera con las mismas reglas. La línea base vuelve a calentarse (30 s), con θ0 mientras tanto.
- **Un switch:** sus reglas y meters se pierden; M4b repone el pool y, si el ataque sigue, lo vuelve a detectar.
- **Reinstalar `tel354.base`, M1 o M5** (p. ej., la fase 3 de R5): M4b sigue activo. Mientras M1 no está, no hay sesiones y M4b no limita orígenes; mientras M5 no está, usa un tope local de 16 entradas por switch.

## 9. Archivos de la v10.6

| Archivo | Cambio |
|---|---|
| `r4-ddos/onos-app-m4b/…/M4bManager.java`, `M4bConfig.java`, `M4bServicio.java` | M4b: lectura de contadores, alarma, límites 120 y 350, pool de meters, reserva, adopción y consola |
| `r4-ddos/onos-app-m4b/…/nucleo/*.java` | Núcleo sin ONOS: línea base, víctima, contador, copia de permisos, liberación de orígenes |
| `r4-ddos/onos-app-m4b/…/cli/*.java` | `tel354:r4`, `tel354:r4-modo`, `tel354:r4-liberar` |
| `r4-ddos/onos-app-m4b/probar_m4b.sh`, `src/test/…/NucleoPrueba.java` | Prueba del núcleo (66 verificaciones en la v10.6.1, con la N13 de rampa) |
| `r4-ddos/instalar_r4.sh`, `r4-ddos/config/r4-netcfg.json` | Instalación y parámetros |
| `r4-ddos/pruebas/pruebas_r4.py` | Mediciones: servicio, tasa entregada y tasa ofrecida (no genera carga) |
| `r4-ddos/pruebas/synflood.py` (v10.6.1) | Emisor de SYN por socket crudo, para los hosts sin hping3 |
| `r4-ddos/README.md`, `README.md`, `docs/README.md` | Descripción de R4 y una fila en cada índice |

*Tabla 6. Cambios de la v10.6*

---

## 10. Cambios de la v10.6.1 (18/12/2026)

**Motivo: hallazgo R4-F-01 (evasión por rampa).** En R4-05, cuatro orígenes con ~8 100 pps en total no dieron alarma: la primera muestra, tomada mientras los emisores arrancaban, quedó justo bajo θ0 y se aprendió. Desde una base en cero, una muestra x deja θ = 0,2·x + 3·0,4·x = 1,4·x; con x ≈ 5 900 pps, θ subió sobre el ataque completo, que también se aprendió (θ llegó a 16 000 pps). Un atacante puede repetirlo a propósito subiendo en pasos de ×1,4.

**Corrección.** Dos parámetros nuevos de la línea base, en la network config:

| Parámetro | Valor | Efecto |
|---|---|---|
| `aprendizajeMax` (γ) | 0,5 | Una muestra bajo θ solo se aprende si x ≤ max(μ + kσ, γ·θ0); si lo supera, se descarta (no es alarma). Una subida brusca ya no infla σ |
| `techo` (β) | 1,5 | θ ≤ β·θ0 = 9 000 pps / 45 Mb/s, aunque la línea base crezca |

*Tabla 7. Parámetros de la v10.6.1*

| Archivo | Cambio |
|---|---|
| `nucleo/LineaBase.java` | `aprende(x, θ0, k, γ)` y `umbral(…, β)` con techo |
| `nucleo/Victima.java` | Aprende solo si `aprende` lo permite; umbral con techo |
| `nucleo/Parametros.java`, `M4bConfig.java`, `config/r4-netcfg.json` | Parámetros `aprendizajeMax` y `techo` (la consola los muestra como γ y β) |
| `src/test/…/NucleoPrueba.java` | Caso N13: la rampa se aprende en la v10.6 y da ALARMA y ESCALAR en la v10.6.1; el tráfico legítimo bajo y variable no da alarma; θ nunca pasa de 9 000 |
| `pruebas/synflood.py` | Emisor de SYN para los Ubuntu (el repositorio de seguridad de Ubuntu no respondía y no se pudo instalar hping3) |

*Tabla 8. Archivos de la v10.6.1*

**Despliegue.** Solo en VM-CLUSTER, que es donde se compila M4b: reemplazar `r4-ddos/` (respaldo en `/root/r4-ddos.v106.bak`) y ejecutar `bash r4-ddos/instalar_r4.sh`. Debe dar 66 de 66, y `onos-cli 3 "tel354:r4"` debe mostrar `γ 0.50, β 1.5` en la línea de parámetros. La línea base empieza de cero al reinstalar (30 s de calentamiento).

**Verificación (18/12/2026).** Con la misma carga que se aprendía, M4b dio alarma a 5 055 ms de cruzar θ (μ = 290, θ = 6 000), escaló a la 350 a 10 393 ms de la alarma y lo entregado bajó de ~8 150 a 4 000 pps. No hace falta repetir R4-01 a R4-04: sus tráficos legítimos quedan muy bajo γ·θ0 y sus ataques cruzaban θ0 en la primera muestra.

### 10.1 Notas de método para repetir las pruebas

- **Cada SYN de hping3 se mide doble.** El servidor responde SYN-ACK y el host, que no abrió la conexión, contesta RST hacia el servidor: M4b, la regla 520 y `puerto` cuentan SYN + RST. Un origen supera r_o = 2 500 pps desde ≈ 1 250 SYN/s, y la víctima supera θ0 con ≈ 3 000 SYN/s en total.
- **R4-05 (ataque distribuido):** cuatro orígenes a ≈ 1 000 SYN/s cada uno: `hping3 -q -S -p 443 -i u900 10.200.1.10` en las Kali y `python3 r4-ddos/pruebas/synflood.py 10.200.1.10 443 60 1200` en los Ubuntu. Con dos orígenes no se puede: 2 × 2 500 < 6 000.
- **R2 filtra antes que R4.** Hacia S-RECURSOS solo se permite tcp:443 y tcp:8443 (el UDP se descarta en el acceso y la víctima ve 0 pps), y cada alumno solo llega a los servidores de sus cursos (alumno13 no llega a S-CURSOS).
- **Bitácoras.** Cada instancia registra los orígenes de sus switches: onos-3 la víctima y SW-A2; onos-2 SW-A1. En un ataque con orígenes en los dos pabellones, consultar `onos-cli 2` y `onos-cli 3`.
- **Meters.** Los descartes del meter de la 350 se leen con `ovs-ofctl -O OpenFlow13 meter-stats br0` **mientras está activa**: al retirarla, M4b borra el meter.
- **CPU de OVS.** El descarte lo hace el datapath del kernel: medir el `%si` de la línea `%Cpu(s)` de `top`, no solo `ovs-vswitchd`.
- **Entre pruebas,** esperar a que la víctima vuelva al piso (`μ` ≈ 0 en `tel354:r4`) o atacar otro servidor.

