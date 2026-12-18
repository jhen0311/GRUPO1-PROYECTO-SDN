# r5-perimetral · R5: seguridad perimetral (v10.5)

R5 no es requisito del Grupo 01. La v10.5 despliega el borde que la arquitectura ya contemplaba (F10).

| Pieza | Dónde | Qué hace |
|---|---|---|
| Salida a Internet | SW-C1: `wan0` (puerto interno 4 de br0) + NAT de Linux por `ens3` (`borde_sw_c1.sh`) | La regla 190 de M8 reescribe la MAC hacia `wan0` y copia al IDS (E17). Linux enruta y hace NAT. No se puentea ninguna interfaz física, así que no hay lazo posible |
| Bloqueo por IP | M8 en SW-C1 (reglas 195 y 220, desde `listas/ip_bloqueadas.txt`) | Corta en los dos sentidos el tráfico con las IP de la lista. El paquete va solo al IDS |
| Nada entra sin haberse pedido | NAT y la política `drop` de `forward` que ya tenía SW-C1 | Solo vuelven las respuestas de conexiones abiertas desde adentro. Desde `wan0` solo se reenvía hacia IP públicas (SW-C1 no sirve de puente hacia redes privadas del laboratorio) |
| Bloqueo por dominio | BIND de S-SERVICIOS (`dns/rpz.sh`, zona RPZ) | Los dominios de `listas/dominios_bloqueados.txt` y sus subdominios dan NXDOMAIN |
| Detección | Suricata (`ids/r5.rules`, que genera `actualizar_listas.py`) | Salida hacia IP de la lista (sid 1005001, trojan-activity → M4a → M5 contiene al host), entrada desde ellas (1005002) y HTTP y TLS hacia dominios bloqueados (1005200 y 1005300, trojan-activity) |
| Actualización | `actualizar_listas.py` (en SW-C1) | Lista locales + Feodo Tracker (abuse.ch), tope de 256 IP. Reparte a VM-CLUSTER (network config de M8), al IDS y al DNS, y mide cuánto tarda en llegar al switch |
| Pruebas | `pruebas/pruebas_r5.py` (en un host con sesión) | Tasa de bloqueo, falsos positivos, DNS bloqueado y permitido, y hora de la primera conexión bloqueada |

Los hosts reciben la ruta por defecto por el gateway de su rol al hacer login (`login.sh`; con `TEL354_INTERNET=0` no se agrega).

Reglas en SW-C1 con el borde: 32 + 1 (190) + 2L (195 y 220), con L ≤ 256. Con L = 256 son 545 de las 1 024 entradas del core de referencia (53 %).

La guía de despliegue y de pruebas está en [`docs/GUIA_R5_BORDE_v10.5.md`](../docs/GUIA_R5_BORDE_v10.5.md).
