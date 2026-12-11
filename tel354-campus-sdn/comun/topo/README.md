# topo · Topología del slice

Scripts que preparan los switches, la red de los servidores y, si hace falta, los túneles de los hosts. Ninguno toca la interfaz de gestión.

| Archivo | Dónde | Función |
|---|---|---|
| `slice/mapear_enlaces.py` | Todas las VMs, desde el bastión | Descubre qué interfaz de cada switch va a cada vecino y corrige `topologia_slice.json` |
| `slice/ovs_switch.sh` | Cada switch | Bridge `br0` con dpid y puertos fijos, OpenFlow 1.3, `fail_mode=secure`, control in-band hacia las 3 instancias y techo de Packet-In (`--techo` solo aplica el techo; `--ver` no cambia nada) |
| `slice/red_servidor.sh` | Servidores e IDS | Rutas hacia usuarios y plano de control por el gateway virtual y su ARP estático |
| `slice/tunel_vxlan.sh` | Switches de acceso y hosts | Túnel VXLAN host ↔ switch, solo si la red del slice no reenvía EAPOL |
| `ovs_preparar.sh` | Un switch ya creado | Fija dpid, OpenFlow 1.3 y controladores sin crear el bridge |
| `servicios_coubicados.sh` | Perfil `una_instancia.env` | Todos los servidores en la interfaz de datos del controlador |
| `campus_topo_demo.py` | Mininet | Topología de la maqueta (antecedente) |

## Uso

```bash
bash comun/topo/slice/ovs_switch.sh SW-A1 --ver       # revisar; luego sin --ver
bash comun/topo/slice/red_servidor.sh S-RECURSOS ens4
```

`red_servidor.sh` y los túneles no son persistentes: se vuelven a ejecutar tras reiniciar la VM.
