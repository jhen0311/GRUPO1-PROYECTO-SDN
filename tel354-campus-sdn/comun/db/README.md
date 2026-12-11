# db · Base de datos (PostgreSQL)

Modelo de datos de R1 a R3 y scripts para cargarlo en s-identidad (10.200.3.12).

| Archivo | Contenido |
|---|---|
| `01_schema.sql` | 14 tablas (usuario, rol, sesion, recurso, permiso_rol, incidente, auth_log…), vistas de permisos y el aviso `policy_changed` |
| `02_roles.sql` | Un rol de base de datos por componente con mínimo privilegio (`onos_m1`, `onos_m2`, `onos_m5`, `onos_m6`, `onos_m7` y `radius`) |
| `03_seed_demo.sql` | Pabellones, switches, roles, recursos, cursos y permisos |
| `04_invitado.sql` | Credencial temporal de invitado |
| `05_usuarios_piloto.sql` | Cuentas de prueba (las genera `gen_usuarios.py`) |
| `06_m6.sql` | Disparador que completa las referencias de `auth_log` |
| `07_bloqueo.sql` | Bloqueo de cuenta: 5 fallos en 600 s bloquean la cuenta 900 s (R1-03) |
| `08_una_ip_por_servidor.sql` | Migración: una IP por servidor, el recurso se distingue por el puerto |
| `gen_usuarios.py` | Genera 20 cuentas por rol (`alumno01`, `docente01`, `jp01`, `ti01`…), con clave `<Rol>2026!`, para LDAP y PostgreSQL |
| `setup_db.sh` | Crea las bases `campus` y `kea`, carga los SQL en orden y limita el acceso por TLS a sus clientes |
| `pruebas/prueba_bloqueo.sql` | Prueba unitaria del bloqueo de cuenta |

## Uso (s-identidad)

```bash
python3 comun/db/gen_usuarios.py
bash comun/db/setup_db.sh
su postgres -c "psql -d campus -c '\\dt'"          # comprobar las tablas
```
