# host · Cliente del usuario

Lo que haría el cliente 802.1X del sistema operativo al conectar el cable. Se ejecuta en los hosts (ubuntu-1/2 con `ens4`, kali-1/2 con `eth1`); requiere `wpasupplicant`, `isc-dhcp-client` y `/etc/tel354/certs/ca.pem`.

| Archivo | Función |
|---|---|
| `login.sh <if>` | Pide usuario y clave, autentica con EAP-TTLS (valida la CA de FreeRADIUS) y pide la IP por DHCP. Cierra antes cualquier sesión previa en la interfaz. Si el host no tiene ruta por defecto, la agrega por el gateway del rol (salida a Internet, R5; `TEL354_INTERNET=0` la omite) |
| `logout.sh <if>` | EAPOL-Logoff (M1 cierra la sesión y retira sus reglas), libera el lease y limpia la interfaz |
| `interfaz.sh`, `wpa_accion.sh`, `dhclient-hook-tel354` | Apoyo de los anteriores: nunca tocan la interfaz de gestión |
| `probar_host.sh` | Prueba local de los scripts, sin red |
| `entrar.sh` | Login en un host de Mininet (antecedente) |

```bash
bash r1-identidad/host/login.sh ens4
bash r1-identidad/host/logout.sh ens4
```

En las Kali, antes del primer login: `mkdir -p /etc/tel354 && echo eth0 > /etc/tel354/if_gestion`.
