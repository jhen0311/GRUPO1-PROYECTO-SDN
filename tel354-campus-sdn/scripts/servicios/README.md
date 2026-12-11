# servicios · DNS y recursos de prueba

| Archivo | Dónde | Función |
|---|---|---|
| `setup_dns.sh` | s-servicios | BIND con la zona `campus.pucp.edu.pe` en 10.200.0.14 (p. ej., `paideia` → Campus Virtual) |
| `recursos.py` | s-recursos, s-cursos | Abre un servicio TCP por recurso de `comun/config/recursos_slice.json` y registra cada conexión (`[acceso]`), como evidencia de qué llegó al servidor |
| `dnsmasq.conf`, `start_services.sh`, `stop_services.sh` | Mininet | Servicios de la maqueta (antecedente) |

```bash
bash scripts/servicios/setup_dns.sh                                     # s-servicios
systemd-run --unit tel354-recursos -p WorkingDirectory=$PWD \
  python3 -u scripts/servicios/recursos.py --json comun/config/recursos_slice.json
journalctl -u tel354-recursos --no-pager | grep acceso                  # conexiones recibidas
```
