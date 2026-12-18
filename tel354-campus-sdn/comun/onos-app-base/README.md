# onos-app-base · tel354.base (M7 + M8)

App de ONOS 2.7.0 que instala el **régimen base** de cada switch cuando ONOS lo detecta: las reglas que no dependen de ningún usuario. Sumar un pabellón es insertar una fila en `switch_acceso` (dpid → pabellón), sin editar scripts.

| Módulo (cookie) | Switch | Reglas |
|---|---|---|
| M7 (0x01) | Acceso, Tabla 0 | 900 EAPOL → controlador · 800 ARP por puerto, con meter `ctl_P` · 600 uplink → Tabla 2 · 10 drop |
| M8 (0x05) | Acceso, Tabla 2 | 200 hacia 10.200.0.0/16 y 180 por defecto (pop VLAN → uplink) |
| M8 (0x05) | Core | Por pabellón: 210 (tránsito), 205 (cuarentena) y 200 × 6 roles · 200 por servidor y por IP del plano de control · 190 salida por defecto · 0 drop |
| M8 (0x05) | Core con salida a Internet (SW-C1, R5) | 190 reescribe la MAC hacia `wan0` (puerto 4) y copia al IDS · por cada IP de la lista de bloqueo: 195 (hacia ella) y 220 (desde ella), solo al IDS; tope 256 |

La Tabla 1 del acceso es de M2 y las reglas de cada sesión, de M1. La app concilia de forma idempotente (compara lo deseado con lo instalado y envía solo la diferencia), relee `switch_acceso` cada 30 s y solo programa la instancia master de cada switch.

## Archivos

| Archivo | Función |
|---|---|
| `src/main/java/.../base/` | `BaseManager` (eventos y conciliación), `nucleo/Regimen` (reglas deseadas, sin ONOS), `Traductor` y la consola `tel354:base` |
| `gen_base_netcfg.py` | Genera la network config desde `topologia_slice.json` (y, para SW-C1, la lista `r5-perimetral/listas/ip_bloqueadas.txt`) |
| `instalar_base.sh` | Compila, carga la configuración e instala la app |
| `probar_base.sh` | Prueba de las fórmulas de reglas sin ONOS (solo `javac`) |
| `banco/banco.sh` | Ejecuta la app real contra un ONOS y unos switches simulados (56 verificaciones, con el borde de R5) |

## Uso

```bash
bash comun/onos-app-base/instalar_base.sh [--sin-compilar]
onos-cli todos tel354:base          # estado por switch; tel354:base -r muestra las reglas deseadas
```

Esperado en el slice: switches de acceso con 7/7 reglas y 2/2 meters; SW-C2 con 33 reglas y SW-C1 con 32 (sin R5) o 32 + 1 + 2L con el borde de R5 (35 con la lista de prueba, L = 1).
