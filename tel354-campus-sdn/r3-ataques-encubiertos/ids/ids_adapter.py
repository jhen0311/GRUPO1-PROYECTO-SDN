#!/usr/bin/env python3
"""Adaptador Suricata -> M4a. Lee eve.json, filtra las alertas y las envía a la REST de M4a.

Variables de entorno (todas opcionales):
  EVE        ruta de eve.json                     (/var/log/suricata/eve.json)
  ONOS_URLS  URLs separadas por comas, en orden de preferencia; la primera que responde gana
             slice:  http://127.0.0.1:8181/onos/campus-ids/v1/alertas
             piloto: http://172.16.0.13:8181/onos/campus-ids/v1/alertas,... (ONOS-3 primero)
  ONOS_AUTH  usuario:clave                        (onos:rocks)
  SENSORES   interfaz=nombre separados por comas  (ens4=slice  |  eth0=core2,eth1=core1)
"""
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.request

EVE = os.environ.get("EVE", "/var/log/suricata/eve.json")
URLS = os.environ.get("ONOS_URLS", "http://127.0.0.1:8181/onos/campus-ids/v1/alertas").split(",")
AUTH = base64.b64encode(os.environ.get("ONOS_AUTH", "onos:rocks").encode()).decode()
SENSORES = dict(x.split("=") for x in os.environ.get("SENSORES", "ens4=slice").split(","))
LIMITE_POR_SEG = 20      # un flood no debe saturar la REST
DEDUP_SEG = 5            # la misma (sid, origen, destino) no se reenvía antes de este plazo


def seguir(ruta, espera=0.5):
    """Equivalente a tail -F sobre eve.json. Entrega líneas completas (con su salto de línea).

    - Si logrotate reemplaza el archivo (create), lo reabre y lo lee desde el inicio.
    - Si logrotate lo vacía en el sitio (copytruncate, como en el IDS del slice), el inodo no cambia
      pero el archivo queda más corto que la posición de lectura: vuelve al inicio. Sin esto, el
      adaptador esperaba a que el archivo volviera a crecer hasta su posición antigua y no reenviaba
      nada hasta reiniciarse (hallazgo H-U5, 06/12/2026).
    - Una línea que Suricata todavía está escribiendo se guarda hasta completarla, en vez de
      descartarla como JSON inválido (complemento de H1).
    Se lee en binario para que tell() sea la posición exacta en bytes.
    """
    f = open(ruta, "rb")
    try:
        f.seek(0, os.SEEK_END)
        ino = os.fstat(f.fileno()).st_ino
        pendiente = b""
        while True:
            trozo = f.readline()
            if trozo:
                pendiente += trozo
                if pendiente.endswith(b"\n"):
                    yield pendiente.decode("utf-8", errors="replace")
                    pendiente = b""
                continue
            time.sleep(espera)
            try:
                st = os.stat(ruta)
            except FileNotFoundError:
                continue                              # entre el renombre y la creación del nuevo
            if st.st_ino != ino:
                for resto in iter(f.readline, b""):      # lo último escrito en el archivo viejo
                    pendiente += resto
                    if pendiente.endswith(b"\n"):
                        yield pendiente.decode("utf-8", errors="replace")
                        pendiente = b""
                f.close()
                f = open(ruta, "rb")
                ino = os.fstat(f.fileno()).st_ino
                pendiente = b""
                print("eve.json reemplazado (rotación): se lee el nuevo desde el inicio", file=sys.stderr, flush=True)
            elif st.st_size < f.tell():
                f.seek(0)
                pendiente = b""
                print("eve.json vaciado (copytruncate): se vuelve al inicio", file=sys.stderr, flush=True)
    finally:
        f.close()


def normalizar(ev):
    """Cuerpo para la REST de M4a, o None si a la alerta le falta un campo obligatorio.

    Obligatorios: el bloque alert con signature_id, src_ip y dest_ip (sin ellos M4a no puede
    asociar la alerta a una sesión ni a un destino). Antes se leían con ev[...] y una alerta
    incompleta lanzaba KeyError y cortaba el bucle del adaptador (hallazgo H1).
    """
    if not isinstance(ev, dict):
        return None
    a = ev.get("alert")
    if not isinstance(a, dict):
        return None
    src, dst, sid = ev.get("src_ip"), ev.get("dest_ip"), a.get("signature_id")
    if not src or not dst or sid is None:
        return None
    return {
        "src_ip": src,
        "dst_ip": dst,
        "dst_port": ev.get("dest_port", 0),
        "proto": str(ev.get("proto") or "TCP").lower(),
        "sid": sid,
        "categoria": a.get("category", ""),     # texto de la clasificación, no el nombre corto del classtype
        "firma": a.get("signature", ""),
        "severidad": a.get("severity", 3),
        "sensor": SENSORES.get(ev.get("in_iface", ""), ev.get("in_iface", "")),
    }


def enviar(p):
    """True si ONOS procesó la alerta (cualquier 2xx o 4xx). False si hay que reintentar."""
    cuerpo = json.dumps(p).encode()
    for url in URLS:
        req = urllib.request.Request(url, data=cuerpo, method="POST", headers={
            "Content-Type": "application/json", "Authorization": "Basic " + AUTH})
        try:
            with urllib.request.urlopen(req, timeout=3) as r:
                print("OK", r.status, r.read().decode(), p["sid"], p["src_ip"], flush=True)
                return True
        except urllib.error.HTTPError as e:
            if e.code < 500:                      # 400/401/403: reintentar no cambia nada
                print("RECHAZADA", e.code, p, file=sys.stderr, flush=True)
                return True
        except (urllib.error.URLError, OSError):
            pass                                  # probar la siguiente instancia
    return False


def procesar(linea, estado):
    """Una línea de eve.json: filtra, normaliza, deduplica, limita y envía."""
    try:
        ev = json.loads(linea)
    except ValueError:
        return
    if not isinstance(ev, dict) or ev.get("event_type") != "alert":
        return
    p = normalizar(ev)
    if p is None:
        estado["descartadas"] += 1
        if estado["descartadas"] in (1, 10, 100) or estado["descartadas"] % 1000 == 0:
            print("Alerta incompleta descartada (total %d): %s" % (estado["descartadas"], linea[:200].strip()),
                  file=sys.stderr, flush=True)
        return
    vistos = estado["vistos"]
    k = (p["sid"], p["src_ip"], p["dst_ip"])
    ahora = time.time()
    if ahora - vistos.get(k, 0) < DEDUP_SEG:
        return
    vistos[k] = ahora
    if ahora - estado["t0"] >= 1:
        estado["cuenta"], estado["t0"] = 0, ahora
    estado["cuenta"] += 1
    if estado["cuenta"] > LIMITE_POR_SEG:
        return
    for espera in (0, 1, 3):                      # reintentos con espera creciente
        time.sleep(espera)
        if enviar(p):
            break
    else:
        print("ONOS no respondió, alerta perdida:", p, file=sys.stderr, flush=True)
    if len(vistos) > 5000:
        estado["vistos"] = {kk: v for kk, v in vistos.items() if ahora - v < DEDUP_SEG}


def main():
    estado = {"vistos": {}, "cuenta": 0, "t0": time.time(), "descartadas": 0}
    for linea in seguir(EVE):
        try:
            procesar(linea, estado)
        except Exception as e:                    # una línea rara no debe detener el adaptador
            print("Error al procesar una línea (%s: %s); se sigue con la siguiente"
                  % (type(e).__name__, e), file=sys.stderr, flush=True)


if __name__ == "__main__":
    main()
