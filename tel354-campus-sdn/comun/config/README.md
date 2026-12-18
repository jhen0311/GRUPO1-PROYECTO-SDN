# config · Perfil del entorno

Archivos que describen el entorno. Los scripts y las apps leen de aquí sus direcciones, interfaces y parámetros.

| Archivo | Contenido |
|---|---|
| `slice.env` | **Perfil del slice (vigente)**: IP de las instancias, de los servidores y del plano de control, interfaces, credenciales de prueba, techo de Packet-In e imágenes de Docker |
| `topologia_slice.json` | Switches (dpid, IP LOCAL, puerto OpenFlow ↔ interfaz), enlaces y servidores con sus MAC. En SW-C1, el puerto 4 es `wan0` (interno, R5) y `salida`/`salida_mac` llevan la regla 190 hacia él |
| `recursos_slice.json` | Catálogo de recursos (IP y puerto) que levanta `scripts/servicios/recursos.py` |
| `fijar_mac.py` | Anota la MAC de cada servidor en la topología; `--ver` lista las que faltan |
| `una_instancia.env` | Perfil alternativo: un solo ONOS con los servidores en la misma VM |
| `demo.env` | Perfil de la maqueta de Mininet (antecedente) |

Para otro entorno basta con ajustar `slice.env` y `topologia_slice.json`. `comun/topo/slice/mapear_enlaces.py` corrige las interfaces de la topología a partir de lo que ve en las VMs.
