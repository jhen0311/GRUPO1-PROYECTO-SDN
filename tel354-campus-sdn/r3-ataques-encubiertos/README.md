# r3-ataques-encubiertos · R3: detección y mitigación de ataques encubiertos

Detecta lo que hace mal un usuario ya autenticado (escaneo de puertos y de red, insistencia sobre recursos negados, ataques coordinados, suplantación de IP o ARP, fuerza bruta y peticiones maliciosas) y lo contiene de forma escalonada: N1 bloquea un destino, N2 restringe la sesión y N3 (cuarentena) exige confirmación de TI o evidencia inequívoca.

| Subdirectorio | Contenido |
|---|---|
| [`onos-app-m3/`](onos-app-m3/README.md) | M3 (`tel354.m3`): contadores de las reglas vigiladas |
| [`onos-app-m4a/`](onos-app-m4a/README.md) | M4a (`tel354.m4a`): ventanas deslizantes y alertas del IDS |
| [`onos-app-m5/`](onos-app-m5/README.md) | M5 (`tel354.m5`): incidentes, contención, REST y consola de TI |
| [`m6-auditoria/`](m6-auditoria/README.md) | M6: auditoría en `auth_log` (servicio Python en vm-cluster) |
| [`ids/`](ids/README.md) | Suricata y su adaptador hacia M4a |
| [`config/`](config/README.md) | Umbrales, ventanas y criticidad (network config) |
| [`pruebas/`](pruebas/README.md) | Generador de ataques para las pruebas |
| [`docs/`](docs/README.md) | Diseño de bajo nivel de R3 y sus figuras |

M2 (denegación, fuente principal de evidencia) está en `../r2-autorizacion/onos-app-m2`.

## Instalación (vm-cluster)

```bash
bash r3-ataques-encubiertos/instalar_r3.sh [--sin-compilar] m2 m3 m4a m5    # en ese orden; carga config/
```

## Modos

`onos-cli 1 "tel354:r3-modo OBSERVACION"` registra los incidentes sin contener (para medir y calibrar); `ACTIVO` aplica la contención. Los incidentes se revisan con `tel354:incidentes` y se resuelven con `tel354:incidente-confirmar` o `tel354:incidente-descartar`.
