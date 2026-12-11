# onos-app-m4a · M4a: detección por ventanas (tel354.m4a)

Cuenta, por sesión y en ventanas deslizantes de 10 s y 600 s, los puertos distintos (P), destinos distintos (D) y denegaciones (N) que generan los eventos de M2, y los orígenes distintos contra un destino (F). Al llegar a un umbral publica `ThreatSuspected` hacia M5. La suplantación (BindingViolation de M1) se reporta de inmediato.

También recibe las alertas del IDS por su REST propia: `POST /onos/campus-ids/v1/alertas`.

| Umbral | Ventana de 10 s | Ventana de 600 s |
|---|---|---|
| Puertos distintos a un destino (P) | 10 | 30 |
| Destinos distintos (D) | 8 | 24 |
| Denegaciones (N) | — | 30 |

Los umbrales se cambian en `../config/r3-netcfg.json`, sin recompilar. Log: `onos-logs "M4a" 20` (líneas `ThreatSuspected` e `IdsAlert`).
