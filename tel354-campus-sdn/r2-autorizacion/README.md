# r2-autorizacion · R2: restricción de recursos privilegiados

Cada usuario solo alcanza los recursos que su rol (o su inscripción en un curso) permite. La matriz rol × recurso de PostgreSQL se instala como reglas 100 en la Tabla 1 de cada switch de acceso antes de que llegue cualquier usuario, así que el número de reglas no crece con los usuarios. Lo no autorizado cae en la regla de captura 55: M2 instala un DROP de 8 s y publica la denegación, que R3 usa como evidencia.

| Subdirectorio | Contenido |
|---|---|
| [`onos-app-m2/`](onos-app-m2/README.md) | M2 (`tel354.m2`): Tabla 1, cambios de política en caliente y denegación |
| [`proactivo/`](proactivo/README.md) | Scripts REST anteriores a las apps (solo diagnóstico) |
| [`tests/`](tests/README.md) | Pruebas de alcance y de conteo de reglas (maqueta) |

Los permisos se cambian en la base (`permiso_rol`, `recurso`, `inscripcion`): M2 recibe el aviso `policy_changed` y ajusta solo las reglas afectadas, sin reiniciar nada.
