# scripts · Utilidades generales

| Archivo | Dónde | Función |
|---|---|---|
| `gen_certs.sh` | s-identidad | CA propia y certificados de servidor (EAP-TTLS, LDAPS y PostgreSQL). `ca.pem` se copia luego a vm-cluster y a los hosts |
| `probar_unitarias.sh` | Cualquier VM con Java 11 | Pruebas unitarias del núcleo de M1 (relay DHCP), M2, M5, tel354.base, M6 y el adaptador del IDS, sin ONOS; `--bd` agrega la prueba SQL del bloqueo de cuenta |
| [`servicios/`](servicios/README.md) | s-servicios, s-recursos, s-cursos | DNS del campus y servicios de prueba que hacen de recursos |
| `instalar_dependencias.sh` | Mininet-VM | Dependencias de la maqueta (antecedente) |
| `evidencias_r1r2.sh` | Mininet-VM | Métricas de R1 y R2 en la maqueta (antecedente) |

```bash
bash scripts/probar_unitarias.sh          # sale con 0 solo si todas pasan
```
