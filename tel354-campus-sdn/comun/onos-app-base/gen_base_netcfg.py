#!/usr/bin/env python3
"""
gen_base_netcfg.py - Network config de tel354.base (M7 + M8) a partir del perfil (TEL354_ENV).

Un core (perfil con DPID_CORE, p. ej. una_instancia.env, slice del LAB5):
  core      of:DPID_CORE
  destinos  10.200.0.0/16 -> MAC de IF_DATOS (interfaz de datos del controlador, donde están
            coubicados los servicios), por PUERTO_SERVIDORES del perfil. Fijarlo es lo robusto:
            con 0 la app lo descubre como el único puerto del core sin enlace, y eso falla si un
            pabellón está apagado al arrancar (banco de pruebas, E14)

Dos cores (slice.env, piloto del LAB6): "cores", desde comun/config/topologia_slice.json
  SW-C1  cada servidor 10.200.x.y/32 -> hacia SW-C2; plano de control: los nodos de SW-C1 con su
         MAC por el puerto 3, los de SW-C2 hacia SW-C2; resto de IPv4 -> Internet + espejo al IDS (5).
         v8: "salida" 0 en topologia_slice.json = sin salida por defecto (el slice no tiene puerto WAN
         en el bridge de SW-C1); la regla 190 no se instala y tampoco la copia del edge (E17)
         R5 (v10.5): "salida" 4 (wan0, puerto interno hacia el NAT de SW-C1) con "salida_mac": la
         190 reescribe la MAC de destino y M8 agrega el borde (195 y 220 por cada IP de
         r5-perimetral/listas/ip_bloqueadas.txt; otra lista con BLOQUEO_IP=<archivo>)
  SW-C2  cada servidor 10.200.x.y/32 -> su MAC, su puerto + espejo al IDS (8), salvo el propio IDS
         (v8: el IDS cuelga del mismo puerto 8, que lleva el espejo E11 y sus alertas);
         plano de control igual que SW-C1; resto de IPv4 -> hacia SW-C1
  Cada core manda al otro solo lo que el otro entrega (servidores, nodos y pabellones propios): un
  10.200.0.0/16 en SW-C1 haría rebotar entre los cores, sin fin, un paquete a una 10.200.x.y que no
  existe (SW-C2 lo devolvería por su salida por defecto). Por eso van los /32, como en base_slice.py.
  Las MAC de los servidores se anotan antes con comun/config/fijar_mac.py; la del host de
  VM-CLUSTER (172.16.0.10) se lee de IF_SWC1, por eso se corre en VM-CLUSTER.

En ambos casos: jdbc con el rol onos_m7 (solo SELECT sobre switch_acceso). Los switches de acceso
no van aquí: salen de la tabla switch_acceso (dpid -> pabellón).

Uso (en el controlador, desde la raíz del repositorio):
  python3 comun/onos-app-base/gen_base_netcfg.py > /tmp/base-netcfg.json             # piloto
  python3 comun/onos-app-base/gen_base_netcfg.py --sin-espejo                        # sin copias al IDS
  TEL354_ENV=una_instancia.env python3 comun/onos-app-base/gen_base_netcfg.py > /tmp/base-netcfg.json
"""
import json, os, sys

RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
SIN_ESPEJO = "--sin-espejo" in sys.argv


def leer_env(ruta):
    v = {}
    for linea in open(ruta, encoding="utf-8"):
        linea = linea.split("#")[0].strip()
        if "=" in linea:
            k, x = linea.split("=", 1)
            v[k.strip()] = x.strip().strip('"')
    return v


def mac_local(ifname):
    try:
        return open(f"/sys/class/net/{ifname}/address").read().strip()
    except OSError:
        return None


def un_core(E):
    ifd = E.get("IF_DATOS", "ens4")
    mac = mac_local(ifd)
    if not mac:
        sys.exit(f"No existe la interfaz {ifd} (IF_DATOS): correr en el controlador")
    puerto = int(os.environ.get("PUERTO_SERVIDORES", E.get("PUERTO_SERVIDORES", 0)))
    return {"core": f"of:{E['DPID_CORE']}",
            "destinos": [{"prefijo": "10.200.0.0/16", "mac": mac, "puerto": puerto}]}


def lista_bloqueo():
    """Prefijos IPv4 de la lista de bloqueo del borde (R5): uno por línea, # comenta, sin máscara = /32."""
    import ipaddress
    ruta = os.environ.get("BLOQUEO_IP", os.path.join(RAIZ, "r5-perimetral", "listas", "ip_bloqueadas.txt"))
    if not os.path.exists(ruta):
        return []
    l = []
    for linea in open(ruta, encoding="utf-8"):
        x = linea.split("#")[0].strip()
        if not x:
            continue
        try:
            red = ipaddress.ip_network(x, strict=False)
        except ValueError:
            print(f"lista de bloqueo: se omite '{x}' (no es IPv4)", file=sys.stderr)
            continue
        if red.version != 4 or red.is_private or red.is_loopback or red.is_multicast:
            print(f"lista de bloqueo: se omite {red} (no es una IP pública)", file=sys.stderr)
            continue
        if str(red) not in l:
            l.append(str(red))
    return l


def dos_cores(E):
    T = json.load(open(os.path.join(RAIZ, "comun", "config", "topologia_slice.json"), encoding="utf-8"))
    sw, cores = T["switches"], T["cores"]
    espejos = {} if SIN_ESPEJO else T.get("espejos", {})
    faltan = [n for n, d in T["servidores"].items() if d.get("mac", "RELLENAR") == "RELLENAR"]
    if faltan:
        sys.exit("Faltan las MAC de " + ", ".join(faltan) + ": python3 comun/config/fijar_mac.py <servidor> <mac>"
                 " (red_servidor.sh la imprime en cada VM)")
    control = dict(T["control"])
    if control["Controlador"].get("mac", "RELLENAR") == "RELLENAR":
        mac = mac_local(E.get("IF_SWC1", "ens4"))
        if not mac:
            sys.exit(f"No existe la interfaz {E.get('IF_SWC1', 'ens4')} (IF_SWC1): correr en VM-CLUSTER")
        control["Controlador"] = dict(control["Controlador"], mac=mac)

    def hacia(nombre, otro):
        return cores[nombre][f"hacia_{otro}"]

    salida = []
    for nombre in ("SW-C1", "SW-C2"):
        otro = "SW-C2" if nombre == "SW-C1" else "SW-C1"
        destinos = []
        # Servidores: todos cuelgan de SW-C2
        for srv, d in T["servidores"].items():
            for ip in d["ips"]:
                if nombre == "SW-C2":
                    x = {"prefijo": f"{ip}/32", "mac": d["mac"], "puerto": d["puerto_sw_c2"]}
                    if srv != "IDS-Suricata" and espejos.get(nombre):
                        x["espejo"] = espejos[nombre]
                else:
                    x = {"prefijo": f"{ip}/32", "puerto": hacia(nombre, otro)}
                destinos.append(x)
        # Plano de control: host de VM-CLUSTER y las tres instancias
        for nodo, d in control.items():
            if d["switch"] == nombre:
                destinos.append({"prefijo": f"{d['ip']}/32", "mac": d["mac"], "puerto": d["puerto"]})
            else:
                destinos.append({"prefijo": f"{d['ip']}/32", "puerto": hacia(nombre, otro)})
        defecto = {"puerto": cores[nombre]["salida"]}
        if nombre == "SW-C1" and espejos.get(nombre):
            defecto["espejo"] = espejos[nombre]
        core = {"id": sw[nombre]["dpid"],
                "haciaCores": {sw[otro]["dpid"]: hacia(nombre, otro)},
                "destinos": destinos,
                "defecto": defecto}
        if cores[nombre].get("salida_mac") and cores[nombre]["salida"] > 0:
            defecto["mac"] = cores[nombre]["salida_mac"]          # R5: borde con NAT en el switch
            core["bloqueo"] = lista_bloqueo()
        salida.append(core)
    return {"cores": salida}


E = leer_env(os.path.join(RAIZ, "comun", "config", os.environ.get("TEL354_ENV", "slice.env")))
base = un_core(E) if E.get("DPID_CORE") else dos_cores(E)
base.update({
    "ctlPps": 10,
    "ctlRafaga": 10,
    "conciliarSeg": 30,
    "jdbcUrl": f"jdbc:postgresql://{E['IP_PG']}:5432/{E.get('PG_DB', 'campus')}"
               "?ssl=true&sslmode=verify-ca&sslrootcert=/etc/tel354/certs/ca.pem",
    "jdbcUsuario": "onos_m7",
    "jdbcClave": "m7-demo",
})
print(json.dumps({"apps": {"tel354.base": {"base": base}}}, indent=2, ensure_ascii=False))
