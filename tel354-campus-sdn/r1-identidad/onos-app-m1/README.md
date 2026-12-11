# onos-app-m1 · M1: identidad y sesiones (tel354.m1)

App de ONOS 2.7.0 que actúa como autenticador 802.1X de paso (RFC 3579) y es la única dueña de las sesiones.

| Función | Detalle |
|---|---|
| Autenticador | Traduce EAPOL ↔ RADIUS hacia FreeRADIUS (10.200.3.10) y verifica el Message-Authenticator |
| Sesiones | Crea, activa, cierra y revoca sesiones; aplica el límite de sesiones del rol; publica `SessionService` y sus eventos |
| Relay DHCP | Reenvía a Kea (10.200.0.13) con la opción 82 (rol y pabellón) |
| Proxy ARP | Responde solo el ARP del gateway virtual; detecta suplantación (BindingViolation) para R3 |
| Clúster | Solo actúa la instancia master del switch; las sesiones se reconstruyen desde PostgreSQL al cambiar de master |

| Ruta | Contenido |
|---|---|
| `src/.../m1/nucleo/` | Lógica sin dependencias de ONOS (`Autenticador`, `GestorSesiones`, `RelayDhcp`, `ProxyArp`, `Radius`) |
| `src/.../m1/onos/` | Conexión con ONOS (`M1Manager`, `PlataformaOnos`) |
| `src/.../m1/cli/` | Consola: `tel354:sesiones`, `tel354:sesion <id>`, `tel354:sesion-revocar <id>` |
| `gen_m1_netcfg.py`, `m1-netcfg.json` | Network config generada desde `slice.env` |
| `instalar_m1.sh` | Compila, carga la configuración e instala |
| `banco/` | Banco de pruebas del núcleo con los servicios reales y un switch emulado |

## Uso (vm-cluster)

```bash
bash r1-identidad/onos-app-m1/instalar_m1.sh [--sin-compilar]     # requiere tel354.api y tel354.base
onos-cli todos tel354:sesiones
onos-logs "M1:" 20
```
