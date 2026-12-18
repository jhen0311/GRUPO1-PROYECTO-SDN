# ids · IDS Suricata

Suricata pasivo en la VM ids-suricata. Recibe la copia del tráfico autorizado hacia los servidores (el que el controlador no ve) y detecta fuerza bruta y peticiones maliciosas. Un adaptador lee `eve.json` y envía cada alerta a la REST de M4a, que la asocia a la sesión del origen.

| Archivo | Función |
|---|---|
| `local.rules` | Firmas propias: fuerza bruta SSH (sid 1000001), fuerza bruta HTTP (1000002) y petición maliciosa (1000004) |
| `ids_adapter.py`, `ids-adapter.service` | Adaptador `eve.json` → `POST /onos/campus-ids/v1/alertas`; deduplica en 5 s y limita a 20 alertas/s |
| `instalar_ids.sh` | Instala Suricata (sin editar su `suricata.yaml`) y el adaptador como servicios. Si existe `r5-perimetral/ids/r5.rules` (firmas del borde, R5), la agrega a las reglas |
| `suricata-slice.yaml` | Valores de referencia que aplica el instalador |
| `tests/test_ids_adapter.py` | Pruebas del adaptador |

```bash
bash r3-ataques-encubiertos/ids/instalar_ids.sh          # ids-suricata
systemctl is-active suricata ids-adapter
journalctl -u ids-adapter -f
```
