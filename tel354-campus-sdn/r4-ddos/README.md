# r4-ddos · R4: DDoS de fuerza bruta en la intranet (v10.6.1)

R4 no es requisito del Grupo 01. La v10.6 implementa el módulo que el diseño reservaba (M4b) sin tocar
las demás apps ni lo que agregó R5.

| Pieza | Dónde | Qué hace |
|---|---|---|
| Detección | M4b (`tel354.m4b`), instancia master del core de los servidores (SW-C2) | Cada 5 s lee el contador de la regla 200 de M8 que entrega a cada servidor protegido (10.200.0.0/16). Alarma si la tasa supera θ = max(θ0, μ + 3σ) en pps o en Mb/s durante c = 2 muestras |
| Atribución | M4b, master de cada switch de acceso | Tasa de cada sesión con el contador de su regla 520 (M1). Con alarma, las sesiones sobre r_o son orígenes dominantes |
| Límite por origen | Regla 120 en la Tabla 1 del acceso, cookie 0x07 de M4b | Copia del permiso (60, 100 o 110) que lleva al origen al servidor, reducida a origen/32 y servidor/32, con un meter de L_o pps. No abre nada que la política no conceda. `idle_timeout`: el switch la retira cuando el origen deja de enviar |
| Límite agregado | Regla 350 en el core que entrega al servidor | Si tras e = 2 muestras la víctima sigue sobre θ (ataque distribuido), copia de la 200 con un meter de L_v pps |
| Liberación | M4b | La 350 sale tras q = 3 muestras de calma; cada 120, cuando su origen vuelve bajo r_o (o por idle). Si un límite nunca vio al origen sobre r_o, se registra como falso positivo de atribución |
| Reserva | `MitigationReserveService` de M5, columna R4 (`tel354:reserva`) | Las 120 y 350 cuentan en la reserva de 96 entradas que R3 y R4 comparten. Sin M5, un tope local de 16 por switch |
| Consola | `tel354:r4`, `tel354:r4-modo`, `tel354:r4-liberar` | Estado, modo ACTIVO/OBSERVACION y liberación manual de TI |
| Línea base (v10.6.1) | `aprendizajeMax` (γ = 0,5) y `techo` (β = 1,5) | Solo aprende muestras x ≤ max(μ + kσ, γ·θ0) y θ ≤ β·θ0: una subida en rampa no arrastra el umbral (hallazgo R4-F-01) |
| Pruebas | `pruebas/pruebas_r4.py` (solo mide), `pruebas/synflood.py` (emisor de SYN para hosts sin hping3) y `onos-app-m4b/probar_m4b.sh` | Disponibilidad del servicio, tasa entregada al servidor y prueba del núcleo sin ONOS (66 verificaciones) |

M4b solo declara `tel354.api` en `onos.app.requires`: reinstalar `tel354.base`, M1 o M5 no lo retira; los toma
en caliente cuando vuelven.

Instalar (root en VM-CLUSTER, raíz del repositorio): `bash r4-ddos/instalar_r4.sh`. Parámetros en
`config/r4-netcfg.json`. Guía de despliegue y pruebas: [`docs/GUIA_R4_DDOS_v10.6.md`](../docs/GUIA_R4_DDOS_v10.6.md) (sección 10: cambios de la v10.6.1).
