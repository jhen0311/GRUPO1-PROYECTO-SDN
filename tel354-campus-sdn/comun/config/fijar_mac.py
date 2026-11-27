#!/usr/bin/env python3
"""
fijar_mac.py - Anota en topologia_slice.json la MAC de la interfaz de datos de cada servidor.

Las reglas de SW-C2 reescriben la MAC de destino de lo que va a 10.200.x.y (en el core no hay
router): gen_base_netcfg.py las toma de este archivo. red_servidor.sh imprime la MAC de cada VM.

Uso (en VM-CLUSTER, desde la raíz del repositorio):
  python3 comun/config/fijar_mac.py S-IDENTIDAD fa:16:3e:12:34:56
  python3 comun/config/fijar_mac.py --ver            # MAC anotadas y las que faltan
"""
import json, os, re, sys

RUTA = os.path.join(os.path.dirname(os.path.abspath(__file__)), "topologia_slice.json")
t = json.load(open(RUTA, encoding="utf-8"))
srv = t["servidores"]

if len(sys.argv) == 2 and sys.argv[1] == "--ver":
    for n, d in srv.items():
        print(f"{n:14} {d['mac']:18} puerto {d['puerto_sw_c2']} de SW-C2  {' '.join(d['ips'])}")
    faltan = [n for n, d in srv.items() if d["mac"] == "RELLENAR"]
    print("Faltan: " + (", ".join(faltan) if faltan else "ninguna"))
    sys.exit(0)
if len(sys.argv) != 3 or sys.argv[1] not in srv:
    sys.exit(f"Uso: fijar_mac.py <{'|'.join(srv)}> <mac>   o   fijar_mac.py --ver")
mac = sys.argv[2].lower()
if not re.fullmatch(r"[0-9a-f]{2}(:[0-9a-f]{2}){5}", mac):
    sys.exit(f"MAC no válida: {sys.argv[2]}")
# Se reemplaza solo el valor en el texto, para conservar el formato del archivo
texto = open(RUTA, encoding="utf-8").read()
patron = r'("%s":\s*\{[^}]*?"mac":\s*")[^"]*(")' % re.escape(sys.argv[1])
texto, n = re.subn(patron, lambda m: m.group(1) + mac + m.group(2), texto, count=1)
if n != 1:
    sys.exit("No se encontró la MAC de " + sys.argv[1])
open(RUTA, "w", encoding="utf-8").write(texto)
print(f"{sys.argv[1]}: {mac}")
