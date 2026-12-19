#!/usr/bin/env python3
"""
pruebas_r4.py - Mediciones de R4 (solo biblioteca estándar). No genera carga: mide.

  servicio   desde un host LEGÍTIMO con sesión ACTIVA: cada 0,5 s abre una conexión TCP al recurso
             (por defecto Campus Virtual, 10.200.1.10:443) y pide una respuesta HTTP. Imprime una línea
             por segundo con éxito y tiempo de respuesta, y al final la disponibilidad y el p50/p95.
             Sirve para ver cuánto se degrada el servicio durante una prueba y cuánto tarda en recuperarse.
  puerto     en SW-C2: paquetes por segundo y Mb/s que el switch ENTREGA a un servidor (contadores del
             puerto OpenFlow con ovs-ofctl dump-ports). Con R4 activo, lo entregado queda acotado.
  ritmo      en un host: paquetes por segundo que SALEN por su interfaz (contadores de /sys), para anotar
             la tasa ofrecida real de una prueba.

Uso:
  python3 r4-ddos/pruebas/pruebas_r4.py servicio [--destino 10.200.1.10] [--puerto 443] [-t 120] [--csv f.csv]
  python3 r4-ddos/pruebas/pruebas_r4.py puerto   [--puerto-of 6] [-t 120] [--bridge br0]
  python3 r4-ddos/pruebas/pruebas_r4.py ritmo    [--if eth1] [-t 60]

Indicadores (para el informe):
  disponibilidad  = respuestas correctas / intentos               (durante y después de la prueba)
  degradación     = p95 durante la prueba / p95 sin prueba
  recuperación    = desde el fin de la prueba hasta 5 s seguidos con 100 % de éxito
  entregado       = pps y Mb/s que recibe el servidor (puerto) frente a lo ofrecido (ritmo)
"""
import argparse
import csv
import socket
import subprocess
import time


def hora(t=None):
    t = time.time() if t is None else t
    return time.strftime("%H:%M:%S", time.localtime(t)) + ".%03d" % (int(t * 1000) % 1000)


def pedir(ip, puerto, espera):
    t = time.time()
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.settimeout(espera)
    try:
        s.connect((ip, puerto))
        s.sendall(b"GET / HTTP/1.0\r\n\r\n")
        ok = s.recv(64).startswith(b"HTTP/1.")
        return ok, (time.time() - t) * 1000
    except OSError:
        return False, (time.time() - t) * 1000
    finally:
        s.close()


def percentil(xs, p):
    if not xs:
        return 0.0
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(round(p / 100 * (len(xs) - 1))))]


def servicio(a):
    print(f"== Servicio {a.destino}:{a.puerto} cada 0,5 s durante {a.t} s (inicio {hora()})")
    fin = time.time() + a.t
    ok_tot, n_tot, tiempos, filas = 0, 0, [], []
    seg, ok_s, n_s, ms_s = int(time.time()), 0, 0, []
    while time.time() < fin:
        e, ms = pedir(a.destino, a.puerto, 2.0)
        n_tot += 1
        n_s += 1
        if e:
            ok_tot += 1
            ok_s += 1
            tiempos.append(ms)
            ms_s.append(ms)
        if int(time.time()) != seg:
            prom = sum(ms_s) / len(ms_s) if ms_s else 0
            print(f"   {hora()}  {ok_s}/{n_s} ok  {prom:7.1f} ms")
            filas.append((hora(), ok_s, n_s, round(prom, 1)))
            seg, ok_s, n_s, ms_s = int(time.time()), 0, 0, []
        time.sleep(max(0.0, 0.5 - ms / 1000))
    disp = 100 * ok_tot / n_tot if n_tot else 0
    print(f"   disponibilidad {ok_tot}/{n_tot} = {disp:.1f} % · p50 {percentil(tiempos, 50):.1f} ms · "
          f"p95 {percentil(tiempos, 95):.1f} ms (fin {hora()})")
    if a.csv:
        with open(a.csv, "w", newline="") as f:
            w = csv.writer(f)
            w.writerow(["hora", "ok", "intentos", "ms_promedio"])
            w.writerows(filas)
        print(f"   serie por segundo en {a.csv}")


def contadores_puerto(bridge, puerto):
    out = subprocess.run(["ovs-ofctl", "-O", "OpenFlow13", "dump-ports", bridge, str(puerto)],
                         capture_output=True, text=True, check=True).stdout
    # La línea "tx pkts=…, bytes=…" es lo que el switch entrega al servidor por ese puerto
    for linea in out.splitlines():
        linea = linea.strip()
        if linea.startswith("tx pkts="):
            campos = dict(x.strip().split("=") for x in linea[3:].split(",") if "=" in x)
            return int(campos["pkts"]), int(campos["bytes"])
    raise RuntimeError(f"sin contadores tx para el puerto {puerto}:\n{out}")


def puerto(a):
    print(f"== Entregado por {a.bridge} puerto {a.puerto_of} durante {a.t} s (inicio {hora()})")
    p0, b0 = contadores_puerto(a.bridge, a.puerto_of)
    t0 = time.time()
    pico = 0.0
    for _ in range(a.t):
        time.sleep(1)
        p1, b1 = contadores_puerto(a.bridge, a.puerto_of)
        t1 = time.time()
        pps = (p1 - p0) / (t1 - t0)
        mbps = (b1 - b0) * 8 / (t1 - t0) / 1e6
        pico = max(pico, pps)
        print(f"   {hora()}  {pps:9.0f} pps  {mbps:7.2f} Mb/s")
        p0, b0, t0 = p1, b1, t1
    print(f"   pico entregado {pico:.0f} pps")


def ritmo(a):
    base = f"/sys/class/net/{a.interfaz}/statistics/"
    leer = lambda c: int(open(base + c).read())
    print(f"== Salida de {a.interfaz} durante {a.t} s (inicio {hora()})")
    p0, b0, t0 = leer("tx_packets"), leer("tx_bytes"), time.time()
    for _ in range(a.t):
        time.sleep(1)
        p1, b1, t1 = leer("tx_packets"), leer("tx_bytes"), time.time()
        print(f"   {hora()}  {(p1 - p0) / (t1 - t0):9.0f} pps  {(b1 - b0) * 8 / (t1 - t0) / 1e6:7.2f} Mb/s")
        p0, b0, t0 = p1, b1, t1


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="orden", required=True)
    s = sub.add_parser("servicio")
    s.add_argument("--destino", default="10.200.1.10")
    s.add_argument("--puerto", type=int, default=443)
    s.add_argument("-t", type=int, default=120)
    s.add_argument("--csv")
    s.set_defaults(f=servicio)
    p = sub.add_parser("puerto")
    p.add_argument("--puerto-of", type=int, default=6, help="6 = S-RECURSOS, 4 = S-SERVICIOS (SW-C2)")
    p.add_argument("--bridge", default="br0")
    p.add_argument("-t", type=int, default=120)
    p.set_defaults(f=puerto)
    r = sub.add_parser("ritmo")
    r.add_argument("--if", dest="interfaz", default="eth1")
    r.add_argument("-t", type=int, default=60)
    r.set_defaults(f=ritmo)
    a = ap.parse_args()
    a.f(a)


if __name__ == "__main__":
    main()
