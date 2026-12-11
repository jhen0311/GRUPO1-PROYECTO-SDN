# tests · Pruebas de R2 (maqueta)

| Archivo | Qué hace |
|---|---|
| `export_matriz.py` | Exporta la matriz de permisos a `/tmp/matriz.json` (los hosts no leen la base) |
| `bateria_r2.py` | Desde un host con sesión, intenta cada recurso y mide precisión y alcance frente a la matriz |
| `contar_flows.py` | Compara las entradas de los switches con el modelo de reglas |

Se escribieron para la maqueta de Mininet. En el slice, R2 se prueba con `curl` y `nmap` desde los hosts y `ovs-ofctl` en el switch (casos R2-01 a R2-03 del plan de pruebas).
