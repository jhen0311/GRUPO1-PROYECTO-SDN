#!/usr/bin/env python3
"""
Maestría automática por región (v10.3).

Una región por pabellón (sus switches de acceso) y una por core. Cada región lleva un orden de
instancias: primaria, segunda y tercera. Con el balanceo por regiones del MastershipManager y la
app mlb, ONOS reparte la maestría según ese orden: si cae la primaria, la región pasa a la siguiente
instancia disponible, y cuando la primaria vuelve, la recupera sola.

El orden se deriva de la topología (comun/config/topologia_slice.json), no se escribe a mano:
  - pabellón p: primaria = instancia (p mod n) de la lista ordenada [onos-1, ..., onos-n]; las demás
    en orden ascendente, o descendente si floor(p / n) es impar, para que la carga de una instancia
    caída se reparta entre las restantes;
  - core: primaria = la instancia con enlace in-band directo a ese core (control.<instancia>.switch);
    las demás en orden ascendente.
En el slice resulta P1 -> onos-2, P2 -> onos-3, C1 -> onos-1 y C2 -> onos-3.

Idempotente: crea lo que falta y corrige lo que difiere. La configuración crece con los pabellones,
no con los switches.

Uso (VM-CLUSTER, raíz del repositorio):
  python3 comun/cluster/maestria.py          # aplica regiones, balanceo por regiones y mlb
  python3 comun/cluster/maestria.py --plan   # solo muestra las regiones calculadas
"""
import argparse
import base64
import json
import os
import re
import sys
import urllib.error
import urllib.request

RAIZ = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
COMPONENTE = 'org.onosproject.cluster.impl.MastershipManager'


def perfil(ruta):
    """Lee las variables KEY=VALUE del perfil del slice (ignora comentarios)."""
    v = {}
    for linea in open(ruta, encoding='utf-8'):
        m = re.match(r'^\s*([A-Z0-9_]+)=([^#\s]*)', linea)
        if m:
            v[m.group(1)] = m.group(2).strip('"\'')
    return v


def regiones(topo):
    """Calcula las regiones a partir de la topología."""
    inst = sorted(k for k in topo['control'] if k.startswith('onos-'))
    n = len(inst)
    pab = {}
    for nombre, sw in topo['switches'].items():
        if 'pabellon' in sw:
            pab.setdefault(int(sw['pabellon']), []).append(sw['dpid'])
    out = []
    for p in sorted(pab):
        prim = inst[p % n]
        resto = [i for i in inst if i != prim]
        if (p // n) % 2 == 1:
            resto.reverse()
        out.append({'id': f'P{p}', 'name': f'Pabellon {p}', 'type': 'BUILDING',
                    'masters': [[prim]] + [[i] for i in resto], 'devices': sorted(pab[p])})
    for core in sorted(topo.get('cores', {})):
        directas = [i for i in inst if topo['control'][i].get('switch') == core]
        prim = directas[0] if directas else inst[0]
        resto = [i for i in inst if i != prim]
        rid = 'C' + re.sub(r'\D', '', core) if re.search(r'\d', core) else core
        out.append({'id': rid, 'name': f'Core {core}', 'type': 'LOGICAL_GROUP',
                    'masters': [[prim]] + [[i] for i in resto], 'devices': [topo['switches'][core]['dpid']]})
    return out


class Rest:
    def __init__(self, base, auth):
        self.base = base
        self.hdr = {'Authorization': 'Basic ' + base64.b64encode(auth.encode()).decode(),
                    'Accept': 'application/json'}

    def llamar(self, metodo, ruta, cuerpo=None):
        datos = json.dumps(cuerpo).encode() if cuerpo is not None else None
        h = dict(self.hdr, **({'Content-Type': 'application/json'} if datos is not None else {}))
        req = urllib.request.Request(self.base + ruta, data=datos, method=metodo, headers=h)
        try:
            with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(req, timeout=10) as r:
                txt = r.read().decode() or '{}'
                return r.status, json.loads(txt) if txt.strip().startswith('{') else {}
        except urllib.error.HTTPError as e:
            return e.code, {}


def instancia_viva(env, inst_ids):
    """Devuelve la REST de la primera instancia que responde (no depende de onos-1)."""
    for k in range(1, len(inst_ids) + 1):
        ip = env.get(f'DOCKER_ONOS_{k}')
        if not ip:
            continue
        r = Rest(f'http://{ip}:8181/onos/v1', env.get('ONOS_AUTH', 'onos:rocks'))
        try:
            cod, _ = r.llamar('GET', '/cluster')
            if cod == 200:
                return r, ip
        except OSError:
            pass
    return None, None


def aplicar(rest, regs):
    for g in regs:
        cuerpo = {k: g[k] for k in ('id', 'name', 'type', 'masters')}
        cod, actual = rest.llamar('GET', f"/regions/{g['id']}")
        if cod == 404:
            cod, _ = rest.llamar('POST', '/regions', cuerpo)
            print(f"región {g['id']}: creada (HTTP {cod})")
        elif cod == 200:
            if actual.get('masters') != g['masters'] or actual.get('type') != g['type']:
                cod, _ = rest.llamar('PUT', f"/regions/{g['id']}", cuerpo)
                print(f"región {g['id']}: actualizada (HTTP {cod})")
            else:
                print(f"región {g['id']}: sin cambios")
        else:
            print(f"región {g['id']}: la REST respondió {cod}", file=sys.stderr)
            continue
        _, dev = rest.llamar('GET', f"/regions/{g['id']}/devices")
        faltan = [d for d in g['devices'] if d not in dev.get('deviceIds', [])]
        if faltan:
            cod, _ = rest.llamar('POST', f"/regions/{g['id']}/devices", {'deviceIds': faltan})
            print(f"  + {', '.join(faltan)} (HTTP {cod})")
    cod, _ = rest.llamar('POST', f'/configuration/{COMPONENTE}', {'useRegionForBalanceRoles': 'true'})
    print(f'balanceo por regiones: HTTP {cod}')
    cod, _ = rest.llamar('POST', '/applications/org.onosproject.mlb/active')
    print(f'app mlb activa: HTTP {cod}')


def main():
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[1])
    ap.add_argument('--plan', action='store_true', help='solo mostrar las regiones calculadas')
    ap.add_argument('--topologia', default=os.path.join(RAIZ, 'comun/config/topologia_slice.json'))
    ap.add_argument('--perfil', default=os.path.join(RAIZ, 'comun/config/slice.env'))
    a = ap.parse_args()
    topo = json.load(open(a.topologia, encoding='utf-8'))
    regs = regiones(topo)
    for g in regs:
        orden = ' -> '.join(m[0] for m in g['masters'])
        print(f"{g['id']:4} {g['type']:13} {orden:28} {' '.join(g['devices'])}")
    if a.plan:
        return 0
    env = perfil(a.perfil)
    rest, ip = instancia_viva(env, [g for g in topo['control'] if g.startswith('onos-')])
    if not rest:
        print('ninguna instancia de ONOS responde por REST', file=sys.stderr)
        return 1
    print(f'(REST de {ip})')
    aplicar(rest, regs)
    return 0


if __name__ == '__main__':
    sys.exit(main())
