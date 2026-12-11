# m6-auditoria · M6: auditoría

Registra en la tabla `auth_log` cada evento de seguridad de R1, R2 y R3, para reconstruir incidentes y evidenciar las pruebas. Es un servicio Python en el host de vm-cluster (no una app de ONOS): lee los logs de las tres instancias (`docker logs -f`) y consulta la REST de M5 cada 10 s.

| Archivo | Función |
|---|---|
| `m6_colector.py` | Convierte las líneas con marca de módulo en eventos y descarta duplicados entre instancias (5 s) |
| `m6_registro.py` | Inserta por lotes (1 s o 100 filas) con el rol `onos_m6` (solo INSERT) por TLS; si la base cae, retiene hasta 10 000 filas |
| `instalar_m6.sh`, `m6-auditoria.service`, `m6.env.ejemplo` | Instalación como servicio systemd; la configuración queda en `/etc/tel354/m6.env` |
| `tests/test_m6.py` | Pruebas unitarias |

Eventos: `AUTH_ACEPTADA`, `AUTH_FALLIDA`, `SESION_AUTENTICADA/ACTIVA/CERRADA`, `AUTORIZACION_DENEGADA`, `SUPLANTACION`, `SOSPECHA`, `IDS_ALERTA`, `CONTENCION_APLICADA/RETIRADA`, `CUARENTENA` y `ADMIN_INCIDENTE`. Los bloqueos de cuenta (`CUENTA_BLOQUEADA`, `CUENTA_DESBLOQUEADA`) los escribe PostgreSQL, no M6.

## Uso

```bash
bash r3-ataques-encubiertos/m6-auditoria/instalar_m6.sh      # vm-cluster
journalctl -u m6-auditoria -f
```

En s-identidad:

```bash
su postgres -c "psql -d campus -c \"SELECT ts, evento, sesion_id, detalle->>'usuario' FROM auth_log ORDER BY id DESC LIMIT 10\""
```
