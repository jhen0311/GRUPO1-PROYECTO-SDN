# onos-app-m2 · M2: autorización (tel354.m2)

App de ONOS 2.7.0 que hace cumplir R2.

| Función | Detalle |
|---|---|
| Tabla 1 proactiva | Al detectar cada switch de acceso: una regla 100 por permiso efectivo y las comunes 60 (DNS), 58/57 (cuarentena), 55 (captura con meter de 50 pps), 50 y 0 |
| Política en caliente | `LISTEN policy_changed`: agrega o retira solo las reglas 100 afectadas |
| Denegación | Paquete en la regla 55 de una sesión válida → DROP 150 de 8 s y evento `AuthorizationDenied` |
| Cierre de sesión | Retira los DROP 150 de esa sesión |

| Ruta | Contenido |
|---|---|
| `src/.../m2/nucleo/` | `Politica` y `Tabla1`, sin dependencias de ONOS |
| `src/.../m2/` | `M2Manager`, `BaseDatosM2`, `Traductor` y la consola `tel354:m2` |
| `gen_m2_netcfg.py`, `instalar_m2.sh` | Configuración e instalación |
| `probar_m2.sh` | Prueba del núcleo sin ONOS |

## Uso (vm-cluster)

```bash
bash r2-autorizacion/onos-app-m2/instalar_m2.sh [--sin-compilar]
onos-cli todos tel354:m2           # Tabla 1: 21/21 por switch de acceso (13 permisos + 8 comunes)
```

Prueba rápida: un alumno intenta la BD académica (`curl -m 3 http://10.200.1.10:5432`) y en SW-A1 aparece un DROP 150 (`ovs-ofctl -O OpenFlow13 dump-flows br0 table=1 | grep priority=150`).
