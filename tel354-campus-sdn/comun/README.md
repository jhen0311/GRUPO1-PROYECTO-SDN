# comun · Componentes compartidos

Lo que usan todos los requerimientos: el contrato entre las apps, el régimen base de los switches, el clúster de ONOS, la configuración del entorno, la base de datos y la topología.

| Subdirectorio | Contenido | Dónde se usa |
|---|---|---|
| [`tel354-api/`](tel354-api/README.md) | Bundle común: servicios, eventos, cookies y constantes del pipeline | vm-cluster (primera app que se instala) |
| [`onos-app-base/`](onos-app-base/README.md) | App `tel354.base` (M7 + M8): régimen base y caminos fijos | vm-cluster |
| [`cluster/`](cluster/README.md) | Clúster de 3 ONOS + 3 Atomix, maestría por región y vigía | vm-cluster |
| [`config/`](config/README.md) | Perfil del entorno (`slice.env`), topología y catálogo de recursos | Todas las VMs |
| [`db/`](db/README.md) | Modelo de datos de PostgreSQL, roles y datos de prueba | s-identidad |
| [`topo/`](topo/README.md) | Configuración de los switches, de la red de los servidores y túneles | Switches, servidores y hosts |
| [`lib/`](lib/README.md) | Utilidades comunes de los scripts | Instaladores y scripts de Python |

Todos los scripts leen sus direcciones de `config/slice.env`: cambiar el entorno es editar ese archivo y `config/topologia_slice.json`, no los scripts.
