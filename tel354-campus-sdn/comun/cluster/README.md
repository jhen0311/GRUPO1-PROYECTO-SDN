# cluster · Clúster de ONOS en vm-cluster

Scripts del clúster de control: 3 nodos Atomix 3.1.9 y 3 instancias de ONOS 2.7.0 en Docker, con una red interna (192.168.200.0/24) y una interfaz in-band por instancia (172.16.0.11 a .13) hacia los cores.

| Archivo | Función |
|---|---|
| `cluster.sh` | Crea, recrea y borra el clúster; restablece el in-band; aplica la maestría; instala el vigía; muestra el estado |
| `gen_cluster.py` | Genera la configuración de Atomix y ONOS (`generado/`) desde `slice.env` |
| `maestria.py` | Una región por pabellón y una por core, con su orden de instancias; activa el balanceo por regiones |
| `vigia.sh` | Servicio `tel354-vigia`: al arrancar una instancia, le devuelve el in-band y reaplica la maestría |
| `onos-cli`, `onos-logs` | Consola de Karaf y log de las tres instancias (se copian a `/usr/local/bin`) |

## Uso (vm-cluster)

```bash
bash comun/cluster/cluster.sh crear        # 6 contenedores e interfaces in-band
bash comun/cluster/cluster.sh maestria     # onos-1: SW-C1 · onos-2: SW-A1 · onos-3: SW-A2 y SW-C2
bash comun/cluster/cluster.sh vigia        # recuperación automática tras reiniciar una instancia
bash comun/cluster/cluster.sh estado       # nodos READY y switches disponibles
onos-cli 1 masters                         # onos-cli todos <comando> lo ejecuta en las tres
```

Otros subcomandos: `inband [onos-N]`, `recrear onos-N` (con `--init` y heap fijo) y `borrar`. Si cae una instancia, otra toma sus switches en ≈ 3–5 s; al volver, el vigía la reintegra sola.
