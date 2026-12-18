#!/usr/bin/env python3
"""
pruebas_r5.py - Mediciones de R5 desde un host con sesión ACTIVA (solo biblioteca estándar).

  salida      N conexiones TCP a una IP permitida (por defecto 1.1.1.1:443): éxito y tiempo de conexión
  ip          N conexiones TCP a una IP de la lista negra (1.0.0.1:443): cuántas se bloquean.
              Imprime la hora de la primera, para medir la detección y la mitigación en ONOS
  dns         consultas al DNS del campus (10.200.0.14) por un dominio bloqueado y uno permitido
  todo        las tres, en ese orden (por defecto)

Uso (en el host, después de login.sh):
  python3 r5-perimetral/pruebas/pruebas_r5.py [todo|salida|ip|dns] [-n 20]
      [--permitida 1.1.1.1] [--bloqueada 1.0.0.1] [--puerto 443]
      [--dns 10.200.0.14] [--dominio-bloqueado example.org] [--dominio-permitido example.com]

Indicadores (para el informe):
  tasa de bloqueo       = conexiones a la IP de la lista que no se establecen / N   (meta: 100 %)
  falsos positivos      = conexiones a la IP permitida que fallan / N               (meta: 0 %)
  bloqueo de dominios   = el dominio bloqueado da NXDOMAIN y el permitido resuelve
"""
import argparse
import random
import socket
import struct
import time


def conectar(ip, puerto, espera):
    t = time.time()
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.settimeout(espera)
    try:
        s.connect((ip, puerto))
        return True, (time.time() - t) * 1000
    except OSError:
        return False, (time.time() - t) * 1000
    finally:
        s.close()


def consulta_dns(servidor, nombre, espera=3.0):
    """(rcode, n_respuestas, ms) de una consulta A por UDP, sin depender de dig ni de resolv.conf."""
    qid = random.randint(0, 0xffff)
    q = struct.pack(">HHHHHH", qid, 0x0100, 1, 0, 0, 0)
    q += b"".join(bytes([len(p)]) + p.encode() for p in nombre.strip(".").split(".")) + b"\x00"
    q += struct.pack(">HH", 1, 1)
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.settimeout(espera)
    t = time.time()
    try:
        s.sendto(q, (servidor, 53))
        r, _ = s.recvfrom(4096)
    except OSError:
        return "SIN_RESPUESTA", 0, (time.time() - t) * 1000
    finally:
        s.close()
    ms = (time.time() - t) * 1000
    _, flags, _, an, _, _ = struct.unpack(">HHHHHH", r[:12])
    rcode = {0: "NOERROR", 2: "SERVFAIL", 3: "NXDOMAIN", 5: "REFUSED"}.get(flags & 0xf, str(flags & 0xf))
    return rcode, an, ms


def hora():
    t = time.time()
    return time.strftime("%H:%M:%S", time.localtime(t)) + ".%03d" % (int(t * 1000) % 1000)


def prueba_salida(a):
    print(f"== Salida a Internet: {a.n} conexiones a {a.permitida}:{a.puerto}")
    ok, tiempos = 0, []
    for _ in range(a.n):
        e, ms = conectar(a.permitida, a.puerto, 3)
        ok += e
        if e:
            tiempos.append(ms)
        time.sleep(0.1)
    prom = sum(tiempos) / len(tiempos) if tiempos else 0
    print(f"   establecidas {ok}/{a.n} · falsos positivos {100 * (a.n - ok) / a.n:.0f} % · "
          f"conexión promedio {prom:.1f} ms")
    return ok


def prueba_ip(a):
    print(f"== Bloqueo por IP: {a.n} conexiones a {a.bloqueada}:{a.puerto} (lista negra)")
    print(f"   primera conexión a las {hora()}  <- comparar con IdsAlert de M4a y la contención de M5")
    bloqueadas = 0
    for _ in range(a.n):
        e, _ = conectar(a.bloqueada, a.puerto, 2)
        bloqueadas += not e
        time.sleep(0.1)
    print(f"   bloqueadas {bloqueadas}/{a.n} · tasa de bloqueo {100 * bloqueadas / a.n:.0f} %")
    return bloqueadas


def prueba_dns(a):
    print(f"== Bloqueo por dominio en el DNS del campus ({a.dns})")
    for nombre, esperado in ((a.dominio_bloqueado, "NXDOMAIN"), ("www." + a.dominio_bloqueado, "NXDOMAIN"),
                             (a.dominio_permitido, "NOERROR")):
        rc, an, ms = consulta_dns(a.dns, nombre)
        marca = "OK" if rc == esperado and (rc != "NOERROR" or an > 0) else "REVISAR"
        print(f"   {nombre:28} {rc:9} respuestas {an} · {ms:.1f} ms · esperado {esperado} · {marca}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("que", nargs="?", default="todo", choices=["todo", "salida", "ip", "dns"])
    ap.add_argument("-n", type=int, default=20)
    ap.add_argument("--permitida", default="1.1.1.1")
    ap.add_argument("--bloqueada", default="1.0.0.1")
    ap.add_argument("--puerto", type=int, default=443)
    ap.add_argument("--dns", default="10.200.0.14")
    ap.add_argument("--dominio-bloqueado", default="example.org")
    ap.add_argument("--dominio-permitido", default="example.com")
    a = ap.parse_args()
    if a.que in ("todo", "salida"):
        prueba_salida(a)
    if a.que in ("todo", "dns"):
        prueba_dns(a)
    if a.que in ("todo", "ip"):
        prueba_ip(a)


if __name__ == "__main__":
    main()
