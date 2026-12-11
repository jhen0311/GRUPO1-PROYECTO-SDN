# servicios · Identidad y direccionamiento

| Subdirectorio | VM | Función |
|---|---|---|
| `radius/` | s-identidad | FreeRADIUS 3.2: EAP-TTLS con PAP interno, clave por bind LDAPS, rol desde PostgreSQL y bloqueo de cuenta. M1 es su único cliente (`clients.conf`) |
| `ldap/` | s-identidad | OpenLDAP (`campus.pucp.edu.pe`) con las contraseñas en SHA-512 crypt; carga las cuentas de `usuarios_demo.txt` y `usuarios_piloto.txt` |
| `kea/` | s-servicios | Kea DHCP4 y Control Agent: una subred /20 por rol y un pool /24 por pabellón, leases en PostgreSQL |

## Uso

En s-identidad (después de `scripts/gen_certs.sh` y `comun/db/setup_db.sh`):

```bash
bash r1-identidad/servicios/ldap/setup_ldap.sh
bash r1-identidad/servicios/radius/setup_radius.sh
systemctl enable --now freeradius
```

En s-servicios, cuando el clúster ya alcanza PostgreSQL:

```bash
bash r1-identidad/servicios/kea/setup_kea.sh ens4
```

Otras herramientas: `ldap/agregar_usuarios.sh <lista>` agrega cuentas sin reinstalar slapd y `ldap/crear_invitado.py --horas N` crea una credencial temporal de invitado.
