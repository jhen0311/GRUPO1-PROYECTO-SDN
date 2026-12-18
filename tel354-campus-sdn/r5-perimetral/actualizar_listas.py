#!/usr/bin/env python3
"""
actualizar_listas.py - R5: arma la lista de IP maliciosas del borde, genera las firmas del IDS y las
reparte a quien las usa. Se corre en SW-C1 (tiene Internet y es el bastión: llega por SSH a todas las VMs).

  1. Lista de IP: listas/ip_locales.txt (primero) + la fuente pública (por defecto, la lista
     "recommended" de Feodo Tracker de abuse.ch: servidores de mando de botnets). Solo IPv4 públicas,
     sin repetir, con un tope de 256 (las reglas 195 y 220 de M8 ocupan 2 entradas por IP en SW-C1).
     Se escribe en listas/ip_bloqueadas.txt.
  2. Firmas del IDS: ids/r5.rules (salida hacia IP de la lista, entrada desde ellas, y HTTP y TLS
     hacia dominios bloqueados).
  3. Reparto (salvo --solo-generar), por SSH como root:
       vm-cluster    regenera la network config de tel354.base y la carga en ONOS -> M8 concilia SW-C1
       ids-suricata  ids/cargar_r5.sh (tel354.rules = reglas de R3 + r5.rules, y reinicia Suricata)
       s-servicios   dns/rpz.sh (zona RPZ de BIND con listas/dominios_bloqueados.txt)
     y mide en SW-C1 cuánto tarda la lista en estar instalada en el switch (reglas 195).

Uso (como root en SW-C1, desde la raíz del repositorio):
  python3 r5-perimetral/actualizar_listas.py                  # todo
  python3 r5-perimetral/actualizar_listas.py --sin-fuente     # solo ip_locales.txt
  python3 r5-perimetral/actualizar_listas.py --solo-generar   # escribe los archivos y no reparte
Variables: FUENTE (URL de la lista), TOPE (256), REPO_REMOTO (/root/tel354-campus-sdn).
"""
import ipaddress
import os
import subprocess
import sys
import time
import urllib.request

AQUI = os.path.dirname(os.path.abspath(__file__))
RAIZ = os.path.dirname(AQUI)
FUENTE = os.environ.get("FUENTE", "https://feodotracker.abuse.ch/downloads/ipblocklist_recommended.txt")
TOPE = int(os.environ.get("TOPE", "256"))
REPO = os.environ.get("REPO_REMOTO", "/root/tel354-campus-sdn")
LOCALES = os.path.join(AQUI, "listas", "ip_locales.txt")
FINAL = os.path.join(AQUI, "listas", "ip_bloqueadas.txt")
DOMINIOS = os.path.join(AQUI, "listas", "dominios_bloqueados.txt")
REGLAS = os.path.join(AQUI, "ids", "r5.rules")
SSH = ["ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=5"]


def lineas(texto):
    for x in texto.splitlines():
        x = x.split("#")[0].strip()
        if x:
            yield x


def publica(x):
    """Prefijo IPv4 público normalizado, o None."""
    try:
        red = ipaddress.ip_network(x, strict=False)
    except ValueError:
        return None
    if red.version != 4 or not red.is_global:
        return None
    return str(red)


def descargar(url):
    try:
        with urllib.request.urlopen(url, timeout=15) as r:
            return r.read().decode("utf-8", errors="replace")
    except Exception as e:  # sin Internet o la fuente caída: se sigue con las locales
        print(f"  AVISO: no se pudo descargar {url} ({e}); se usan solo las IP locales", file=sys.stderr)
        return ""


def armar_lista(con_fuente):
    locales = [p for p in map(publica, lineas(open(LOCALES, encoding="utf-8").read())) if p]
    fuente = [p for p in map(publica, lineas(descargar(FUENTE))) if p] if con_fuente else []
    final, vistos = [], set()
    for p in locales + fuente:
        if p not in vistos:
            vistos.add(p)
            final.append(p)
    recortadas = max(0, len(final) - TOPE)
    final = final[:TOPE]
    with open(FINAL, "w", encoding="utf-8") as f:
        f.write("# R5 · Lista FINAL del borde (la genera actualizar_listas.py: locales + fuente pública).\n")
        f.write("# La lee gen_base_netcfg.py (reglas 195 y 220 de M8 en SW-C1). No editar a mano: editar ip_locales.txt.\n")
        f.write(f"# Generada: {time.strftime('%Y-%m-%d %H:%M:%S %z')} · locales {len(locales)} · fuente {len(fuente)}"
                f" ({FUENTE if con_fuente else 'sin fuente'}) · tope {TOPE} · recortadas {recortadas}\n")
        for p in final:
            f.write(p + "\n")
    return final, len(locales), len(fuente), recortadas


def generar_reglas(ips):
    dominios = list(lineas(open(DOMINIOS, encoding="utf-8").read()))
    r = ["# TEL354 R5 - firmas del borde. Las genera r5-perimetral/actualizar_listas.py: no editar a mano.",
         "# classtype trojan-activity -> categoría «A Network Trojan was detected» -> M4a: FIRMA_MALICIOSA",
         "# (M5 contiene al host en su switch de acceso). misc-attack: solo registro."]
    if ips:
        lista = "[" + ",".join(ips) + "]"
        r.append(f'alert ip $HOME_NET any -> {lista} any (msg:"TEL354 R5 salida hacia IP de la lista negra"; '
                 'threshold: type limit, track by_src, count 1, seconds 10; classtype:trojan-activity; sid:1005001; rev:1;)')
        r.append(f'alert ip {lista} any -> $HOME_NET any (msg:"TEL354 R5 entrada desde IP de la lista negra"; '
                 'threshold: type limit, track by_dst, count 1, seconds 10; classtype:misc-attack; sid:1005002; rev:1;)')
    for i, d in enumerate(dominios[:99]):
        d = d.lower().strip(".")
        r.append(f'alert http $HOME_NET any -> any any (msg:"TEL354 R5 HTTP hacia dominio bloqueado ({d})"; '
                 f'flow:established,to_server; http.host; dotprefix; content:".{d}"; nocase; endswith; '
                 f'classtype:trojan-activity; sid:{1005200 + i}; rev:1;)')
        r.append(f'alert tls $HOME_NET any -> any any (msg:"TEL354 R5 TLS hacia dominio bloqueado ({d})"; '
                 f'flow:established,to_server; tls.sni; dotprefix; content:".{d}"; nocase; endswith; '
                 f'classtype:trojan-activity; sid:{1005300 + i}; rev:1;)')
    with open(REGLAS, "w", encoding="utf-8") as f:
        f.write("\n".join(r) + "\n")
    return len([x for x in r if x.startswith("alert")]), len(dominios)


def correr(cmd, que):
    t = time.time()
    p = subprocess.run(cmd, capture_output=True, text=True)
    ms = (time.time() - t) * 1000
    salida = (p.stdout + p.stderr).strip().splitlines()
    print(f"  {que}: {'OK' if p.returncode == 0 else 'FALLA'} ({ms:.0f} ms)")
    for x in salida[-4:]:
        print("    " + x)
    return p.returncode == 0


def copiar(vm, rel):
    return correr(["scp", "-q", "-o", "BatchMode=yes", "-o", "ConnectTimeout=5", os.path.join(RAIZ, rel),
                   f"root@{vm}:{REPO}/{rel}"], f"{vm} ← {rel}")


def reglas_195():
    p = subprocess.run(["ovs-ofctl", "-O", "OpenFlow13", "dump-flows", "br0"], capture_output=True, text=True)
    return sum(1 for x in p.stdout.splitlines() if "priority=195," in x)


def repartir(n_ips):
    print("== vm-cluster: network config de tel354.base (M8)")
    copiar("vm-cluster", "r5-perimetral/listas/ip_bloqueadas.txt")
    t0 = time.time()
    ok = correr(SSH + ["root@vm-cluster",
                       f"cd {REPO} && source comun/config/slice.env && "
                       "python3 comun/onos-app-base/gen_base_netcfg.py > /tmp/base-netcfg.json && "
                       'curl -sf -u "$ONOS_AUTH" -X POST -H "Content-Type: application/json" '
                       '"$ONOS_URL/network/configuration" -d @/tmp/base-netcfg.json && echo cargada'],
                "gen_base_netcfg.py + POST a ONOS")
    if ok and os.path.exists("/usr/bin/ovs-ofctl"):
        while time.time() - t0 < 30 and reglas_195() != n_ips:
            time.sleep(0.05)
        n = reglas_195()
        print(f"  SW-C1: {n} reglas 195 de {n_ips} a los {(time.time() - t0) * 1000:.0f} ms del envío"
              + ("" if n == n_ips else "  <- no coinciden: revisar tel354:base en ONOS"))
    print("== ids-suricata: firmas de R5")
    copiar("ids-suricata", "r5-perimetral/ids/r5.rules")
    copiar("ids-suricata", "r5-perimetral/ids/cargar_r5.sh")
    correr(SSH + ["root@ids-suricata", f"bash {REPO}/r5-perimetral/ids/cargar_r5.sh"], "cargar_r5.sh")
    print("== s-servicios: RPZ del DNS")
    copiar("s-servicios", "r5-perimetral/listas/dominios_bloqueados.txt")
    copiar("s-servicios", "r5-perimetral/dns/rpz.sh")
    correr(SSH + ["root@s-servicios", f"bash {REPO}/r5-perimetral/dns/rpz.sh"], "rpz.sh")


def main():
    con_fuente = "--sin-fuente" not in sys.argv
    t = time.time()
    ips, nl, nf, rec = armar_lista(con_fuente)
    nr, nd = generar_reglas(ips)
    print(f"Lista: {len(ips)} IP ({nl} locales, {nf} de la fuente, {rec} recortadas por el tope de {TOPE}) "
          f"-> {2 * len(ips)} reglas del borde en SW-C1 · {nd} dominios · {nr} firmas en r5.rules "
          f"({(time.time() - t) * 1000:.0f} ms)")
    if "--solo-generar" not in sys.argv:
        repartir(len(ips))


if __name__ == "__main__":
    main()
