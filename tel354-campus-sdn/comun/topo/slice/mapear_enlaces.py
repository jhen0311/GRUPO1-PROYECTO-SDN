#!/usr/bin/env python3
"""
mapear_enlaces.py - Qué interfaz de cada switch va a cada VM del piloto (LAB6, Tabla 3).

El slice filtra LLDP, así que el enlace de cada interfaz no se ve en ONOS ni en el VNRT a simple
vista. Este script lo descubre antes de crear los bridges:

  anunciar SEG   cada VM envía, por cada interfaz de datos y cada segundo, una trama de difusión
                 (EtherType 0x88B5, uso experimental) con su hostname, la interfaz, su MAC y sus IPv4
  escuchar SEG   cada switch anota, por cada interfaz de datos, quién le llega (salida JSON)
  comparar F...  revisa topologia_slice.json (columna nic, MAC de los servidores y del IDS) y
                 slice.env (IDS_IF_ALERTAS, IDS_SENSORES) contra los mapas; --aplicar los corrige

Nunca usa la red de gestión: descarta lo, ens3, la interfaz de la ruta por defecto y las que tienen
IP en 192.168.100.0/24 (en sw-c1 quedan fuera ens3, WAN del VNRT, y ens4, gestión).

Uso (como root). Desde el bastión no hace falta copiar el script a cada VM:
  ssh root@sw-a1 "python3 - anunciar 40" < comun/topo/slice/mapear_enlaces.py
  ssh root@sw-a1 "python3 - escuchar 30" < comun/topo/slice/mapear_enlaces.py > /tmp/mapa-sw-a1.json
  python3 comun/topo/slice/mapear_enlaces.py comparar /tmp/mapa-*.json            # solo revisa
  python3 comun/topo/slice/mapear_enlaces.py comparar /tmp/mapa-*.json --aplicar  # corrige
"""
import ipaddress, json, os, re, select, socket, struct, subprocess, sys, time

ETH_P = 0x88B5
MARCA = b"TEL354MAP|"
GESTION = ipaddress.ip_network("192.168.100.0/24")
EXCLUIR = re.compile(r"^(lo|ens3|br0|ovs-system|docker.*|veth.*|br-.*|mv-.*|vx.*|virbr.*)$")
PACKET_OUTGOING = 4
NOMBRE_HOST = {"Controlador": "vm-cluster"}     # nombre en topologia_slice.json -> hostname


def ip(*args):
    return subprocess.run(["ip", *args], capture_output=True, text=True).stdout


def ipv4_de(i):
    return [l.split()[3] for l in ip("-o", "-4", "addr", "show", "dev", i).splitlines()]


def mac_de(i):
    return open(f"/sys/class/net/{i}/address").read().strip()


def interfaces_datos():
    defecto = set(re.findall(r"\bdev (\S+)", ip("-o", "route", "show", "default")))
    salida = []
    for i in sorted(os.listdir("/sys/class/net")):
        if EXCLUIR.match(i) or i in defecto:
            continue
        try:
            if open(f"/sys/class/net/{i}/type").read().strip() != "1":   # solo Ethernet
                continue
        except OSError:
            continue
        if os.path.isdir(f"/sys/class/net/{i}/bridge"):
            continue
        if any(ipaddress.ip_interface(x).ip in GESTION for x in ipv4_de(i)):
            continue
        salida.append(i)
    return salida


def anunciar(seg):
    host = socket.gethostname()
    socks = {}
    for i in interfaces_datos():
        subprocess.run(["ip", "link", "set", i, "up"], capture_output=True)
        s = socket.socket(socket.AF_PACKET, socket.SOCK_RAW)
        s.bind((i, 0))
        socks[i] = s
    if not socks:
        sys.exit(f"{host}: no hay interfaces de datos")
    fin = time.time() + seg
    while time.time() < fin:
        for i, s in socks.items():
            mac = mac_de(i)
            datos = MARCA + json.dumps({"h": host, "i": i, "m": mac, "ip": ipv4_de(i)}).encode()
            trama = b"\xff" * 6 + bytes.fromhex(mac.replace(":", "")) + struct.pack("!H", ETH_P) + datos
            try:
                s.send(trama + bytes(max(0, 60 - len(trama))))
            except OSError:
                pass
        time.sleep(1)
    print(f"{host}: anunciado por {', '.join(socks)}", file=sys.stderr)


def escuchar(seg):
    host = socket.gethostname()
    socks = {}
    for i in interfaces_datos():
        s = socket.socket(socket.AF_PACKET, socket.SOCK_RAW, socket.htons(ETH_P))
        s.bind((i, ETH_P))
        socks[s] = i
    vistos = {i: {} for i in socks.values()}
    fin = time.time() + seg
    while True:
        resta = fin - time.time()
        if resta <= 0:
            break
        listos, _, _ = select.select(list(socks), [], [], resta)
        for s in listos:
            datos, dir_ = s.recvfrom(2048)
            if dir_[2] == PACKET_OUTGOING:
                continue
            k = datos.find(MARCA)
            if k < 0:
                continue
            try:
                info = json.loads(datos[k + len(MARCA):].rstrip(b"\x00").decode())
            except ValueError:
                continue
            if info.get("h") != host:
                vistos[socks[s]][f"{info['h']}:{info['i']}"] = info
    print(json.dumps({"switch": host, "puertos": {i: sorted(v.values(), key=lambda x: (x["h"], x["i"]))
                                                  for i, v in vistos.items()}}, indent=1))


# --------------------------------------------------------------------- comparar
RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..")
TOPO = os.path.join(RAIZ, "comun", "config", "topologia_slice.json")
ENV = os.path.join(RAIZ, "comun", "config", "slice.env")


def bloque_switch(texto, sw):
    """Inicio y fin del bloque de un switch en el texto de topologia_slice.json (termina en '}}}')."""
    a = texto.index(f'"{sw}": {{"dpid"')
    return a, texto.index("}}}", a) + 3


def comparar(rutas, aplicar):
    T = json.load(open(TOPO, encoding="utf-8"))
    mapas = {}
    for r in rutas:
        d = json.load(open(r, encoding="utf-8"))
        mapas[d["switch"].lower()] = d["puertos"]
    cambios_nic, problemas = {}, 0

    print(f"{'switch':7} {'OF':>3}  {'hacia':13} {'nic archivo':11} {'nic real':9} vecino")
    for sw, ds in T["switches"].items():
        m = mapas.get(sw.lower())
        if m is None:
            print(f"{sw:7}  sin mapa: falta 'escuchar' en {sw.lower()}")
            problemas += 1
            continue
        por_host = {}
        for nic, lista in m.items():
            for x in lista:
                por_host.setdefault(x["h"].lower(), []).append((nic, x))
        usadas = set()
        for n, p in sorted(ds["puertos"].items(), key=lambda x: int(x[0])):
            if p.get("interno"):                      # wan0 (R5): puerto interno de OVS, sin enlace
                continue
            esperado = NOMBRE_HOST.get(p["hacia"], p["hacia"]).lower()
            cand = por_host.get(esperado, [])
            if len(cand) == 1:
                nic, x = cand[0]
                usadas.add(nic)
                estado = "ok" if nic == p["nic"] else "CAMBIA"
                if nic != p["nic"]:
                    cambios_nic[(sw, n)] = nic
                print(f"{sw:7} {n:>3}  {p['hacia']:13} {p['nic']:11} {nic:9} {x['h']}:{x['i']}  {estado}")
            else:
                problemas += 1
                motivo = "no se recibió nada de " + esperado if not cand else \
                    "llega por varias: " + ", ".join(c[0] for c in cand)
                print(f"{sw:7} {n:>3}  {p['hacia']:13} {p['nic']:11} {'?':9} {motivo}")
        for nic, lista in sorted(m.items()):
            if nic not in usadas:
                quien = ", ".join(f"{x['h']}:{x['i']}" for x in lista) or "nadie"
                print(f"{sw:7}   -  (sin puerto OF) {nic:11} {'':9} recibe de: {quien}")

    # Servidores e IDS: su MAC tal como llega a SW-C2; interfaces del IDS hacia cada core
    macs, ids = {}, {}
    for sw_nombre, etiqueta in (("sw-c1", "edge-sw-c1"), ("sw-c2", "servidores-sw-c2")):
        for nic, lista in mapas.get(sw_nombre, {}).items():
            for x in lista:
                if sw_nombre == "sw-c2":
                    for srv in T["servidores"]:
                        if x["h"].lower() == srv.lower():
                            macs[srv] = (x["m"], x["i"], x.get("ip", []))
                if x["h"].lower() == "ids-suricata":
                    ids[sw_nombre] = (x["i"], etiqueta)
    print()
    for srv, d in T["servidores"].items():
        if srv not in macs:
            print(f"{srv:13} no se vio en SW-C2")
            problemas += 1
            continue
        mac, i, ips = macs[srv]
        faltan = [a for a in d["ips"] if not any(x.startswith(a + "/") for x in ips)]
        nota = "" if not faltan else f"  (en {i} faltan {', '.join(faltan)})"
        print(f"{srv:13} {i} {mac}  {'ok' if d['mac'] == mac else 'CAMBIA (' + d['mac'] + ')'}{nota}")
    env_nuevo = {}
    if "sw-c1" in ids and "sw-c2" in ids:
        e17, e11 = ids["sw-c1"][0], ids["sw-c2"][0]
        env_nuevo = {"IDS_IF": f'"{e17} {e11}"', "IDS_SENSORES": f"{e17}=edge-sw-c1,{e11}=servidores-sw-c2",
                     "IDS_IF_ALERTAS": e11}
        print(f"IDS: {e17} -> SW-C1 (E17, espejo del edge), {e11} -> SW-C2 (E11+E12: espejo y alertas, 10.200.0.20)")
    else:
        print("IDS: no se vio en los dos cores")
        problemas += 1

    if not aplicar:
        print("\nSolo revisión. Para corregir: comparar ... --aplicar" if (cambios_nic or macs or env_nuevo) else "")
        return problemas
    texto = open(TOPO, encoding="utf-8").read()
    for (sw, n), nic in cambios_nic.items():
        a, b = bloque_switch(texto, sw)
        parte, k = re.subn(r'("%s":\s*\{"nic":\s*")[^"]*(")' % n, lambda m: m.group(1) + nic + m.group(2),
                           texto[a:b], count=1)
        texto = texto[:a] + parte + texto[b:]
    for srv, (mac, _, _) in macs.items():
        texto = re.sub(r'("%s":\s*\{[^}]*?"mac":\s*")[^"]*(")' % re.escape(srv),
                       lambda m: m.group(1) + mac + m.group(2), texto, count=1)
    open(TOPO, "w", encoding="utf-8").write(texto)
    if env_nuevo:
        env = open(ENV, encoding="utf-8").read()
        for k, v in env_nuevo.items():
            env = re.sub(r'^%s=("[^"]*"|\S+)' % k, lambda m: f"{k}={v}", env, count=1, flags=re.M)
        open(ENV, "w", encoding="utf-8").write(env)
    print(f"\nAplicado: {len(cambios_nic)} interfaces, {len(macs)} MAC" + (", variables del IDS" if env_nuevo else ""))
    return problemas


if __name__ == "__main__":
    a = sys.argv[1:]
    if len(a) >= 2 and a[0] == "anunciar":
        anunciar(int(a[1]))
    elif len(a) >= 2 and a[0] == "escuchar":
        escuchar(int(a[1]))
    elif len(a) >= 2 and a[0] == "comparar":
        sys.exit(1 if comparar([x for x in a[1:] if x != "--aplicar"], "--aplicar" in a) else 0)
    else:
        sys.exit(__doc__)
