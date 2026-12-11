# proactivo · Régimen por REST (diagnóstico)

Scripts que instalaban el régimen base y la Tabla 1 por la REST de ONOS antes de las apps `tel354.base` y `tel354.m2`. Hoy solo sirven para diagnóstico (`--dry-run` muestra las reglas que calcularían).

| Archivo | Entorno |
|---|---|
| `onos_static.py` | Maqueta de Mininet (un core) |
| `base_auto.py`, `base_slice.py` | Slice (dos cores y dos switches de acceso) |

No usarlos junto con las apps: dos reglas con igual tabla, prioridad y coincidencia se pisan.
