# onos-app-m5 · M5: mitigación (tel354.m5)

Recibe las sospechas de M4a, abre o actualiza el incidente en PostgreSQL y decide el nivel de contención con la matriz gravedad del ataque × criticidad del destino:

| Nivel | Acción en el switch de acceso | Duración |
|---|---|---|
| N0 | Solo registro | Mientras siga abierto |
| N1 | Regla 300: bloquea el destino atacado | 900 s, renovable |
| N2 | Reglas 300–302: sin acceso interno, Internet limitado, DNS permitido | 3 600 s, renovable |
| N3 | Cuarentena (VLAN 999), solo con confirmación de TI o evidencia inequívoca | Sanción |

Reserva 96 entradas por switch para la contención y retira las reglas al cerrar la sesión o vencer el plazo.

| Interfaz | Operaciones |
|---|---|
| Consola | `tel354:incidentes`, `tel354:incidente <id>`, `tel354:incidente-confirmar`, `tel354:incidente-descartar`, `tel354:r3-modo`, `tel354:reserva`, `tel354:r3-simular` |
| REST (`/onos/campus/v1`) | `GET incidentes`, `GET incidentes/{id}`, `POST incidentes/{id}/confirmar`, `POST incidentes/{id}/descartar`, `GET`/`PUT r3/modo`, `GET r3/reserva`, `GET sesiones`, `GET sesiones/{id}` |

```bash
bash r3-ataques-encubiertos/onos-app-m5/instalar_m5.sh [--sin-compilar]
bash r3-ataques-encubiertos/onos-app-m5/probar_evaluador.sh       # prueba de la matriz sin ONOS
onos-cli 1 'tel354:incidente-descartar --motivo "fin de prueba" <id>'
```
