# Cambios de la versión 8 (slice real del LAB6)

La v7 se escribió con la topología del informe previo antes de conocer el slice provisto por el VNRT. La v8 la ajusta a lo que el slice trae, sin cambiar el diseño (rol × recurso, VLAN por pabellón, reglas de M1, M2 y M5).

## Lo que cambió

| Archivo | Cambio | Motivo |
|---|---|---|
| `comun/config/topologia_slice.json` | SW-C1 usa ens5–ens8 para los puertos OF 1, 2, 3 y 5; sin puerto 4 (Internet). SW-C2 con 8 puertos (sin el 9). El IDS cuelga del puerto 8 de SW-C2. `salida` de SW-C1 = 0. MAC de los cuatro servidores anotadas | En sw-c1, ens3 es la WAN del VNRT y ens4 la red de gestión (bastión). El slice no trae el enlace E12 |
| `comun/config/slice.env` | `IDS_IF_ALERTAS` y `IDS_SENSORES` para el enlace compartido IDS–SW-C2 (E11 + E12) | Mismo motivo (E12) |
| `comun/topo/slice/ovs_switch.sh` | Verificación previa: rechaza interfaces inexistentes, con IPv4 o con la ruta por defecto; `--ver` la muestra sin tocar OVS | En sw-c1, agregar ens4 al bridge cortaba el bastión y el acceso a todas las VMs |
| `comun/topo/slice/mapear_enlaces.py` (nuevo) | Descubre qué interfaz de cada switch va a cada VM (tramas 0x88B5 de difusión) y corrige `topologia_slice.json` y `slice.env` | El slice filtra LLDP; la correspondencia interfaz ↔ enlace no se ve |
| `r2-autorizacion/proactivo/base_slice.py` | Sin regla 190 cuando `salida` es 0 | Coherencia con la app tel354.base |
| `comun/onos-app-base/gen_base_netcfg.py` | Solo comentarios: `salida` 0 y el puerto 8 compartido | La app ya omite la salida por defecto con puerto 0 y ya hace el espejo con reglas OpenFlow |
| `docs/DESPLIEGUE_LAB6.md` | Tabla 1 con el slice real, Fase 0 por el bastión (root por llave), salida temporal de los hosts para instalar, Fase 2 con el mapeo y la verificación, Fase 3 sobre el netplan existente, Tabla 3 (SW-C1 37 reglas) | Contextualizar la guía |

## Lo que se mantiene

El gateway virtual del plano de control (172.16.0.1) y el de los servidores (10.200.x.1), con ARP estático a `02:00:00:00:00:c8`, ya estaban en `cluster.sh` y `red_servidor.sh`; el netplan de las VMs usa las mismas rutas. El espejo hacia el IDS ya se hacía con una acción `output` adicional en las reglas del core (no con el espejo nativo de OVS), así que el puerto 8 puede llevar a la vez la copia y las alertas.

## Pendientes conocidos

- **Salida a Internet de los usuarios (F10) y espejo del edge (E17).** Sin puerto WAN en el bridge de SW-C1, la regla 190 de SW-C1 no se instala. Alternativa a evaluar: sacar el tráfico por el puerto LOCAL de br0 hacia el NAT de nftables (requiere reescribir la MAC de destino y una ruta de retorno hacia las /12 de usuarios).
- **REST de ONOS para el rol TI (F12).** Dentro de los contenedores solo hay ruta a 10.200.0.0/16; para responder a 10.80.0.0/12 haría falta una ruta adicional por 172.16.0.1.
- **Enlace E12.** Si el VNRT agrega la tercera interfaz al IDS y el noveno puerto a SW-C2, basta volver a la v7 en esas dos entradas.
