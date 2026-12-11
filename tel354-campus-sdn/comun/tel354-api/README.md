# tel354-api · Contrato común de las apps

Bundle OSGi (`tel354.api`) que define lo que las apps comparten, para que todas lo carguen con el mismo classloader:

| Paquete | Contenido |
|---|---|
| `api` | `Cookies` (formato de la cookie de 64 bits: app, tipo, identificador, índice) y `Pipeline` (prioridades, tablas, VLAN y plan de direcciones 10.16.‹16k + p›.0/24) |
| `api.sesion` | `SessionService`, `SessionEvent`, `SesionInfo`, estados y motivos de cierre (implementa M1) |
| `api.r3` | Servicios y eventos de R2 y R3: `AuthorizationService`, `ThreatService`, `CounterService`, `IncidentService`, `IncidentAdminService`, `MitigationReserveService`, y los tipos de incidente, nivel y criticidad |

Cada app registra su servicio con `@Service` y las demás lo obtienen con `@Reference`.

## Instalación

Es la primera app del clúster. En vm-cluster:

```bash
bash comun/tel354-api/instalar_api.sh            # compila, deja el jar en ~/.m2 e instala
bash comun/tel354-api/instalar_api.sh --sin-compilar
```

Reinstalar la API retira en cascada las apps que dependen de ella (M1, M2, M3, M4a, M5): volver a instalarlas en orden.
