#!/usr/bin/env python3
"""Emisor de SYN TCP para las pruebas de R4 en hosts sin hping3 (v10.6.1).

Uso (root, con sesión iniciada en el host):
    python3 r4-ddos/pruebas/synflood.py <destino> <puerto> <segundos> <SYN/s pedidos>
    python3 r4-ddos/pruebas/synflood.py 10.200.1.10 443 60 1200      # ≈ 1 000 SYN/s reales

Envía SYN como `hping3 -S` por un socket crudo; el kernel arma la cabecera IP con la IP de la sesión.
Cada SYN provoca un SYN-ACK del servidor y un RST del host: hacia el servidor viajan 2 paquetes por SYN,
y así lo cuentan M4b, la regla 520 y `pruebas_r4.py puerto`. El ritmo real queda por debajo del pedido
(≈ 0,83 con 1 200 pedidos), por el costo de Python en cada envío. Solo unicast hacia el destino dado.
"""
import random
import socket
import struct
import sys
import time


def suma(b):
    if len(b) % 2:
        b += b"\0"
    s = sum(struct.unpack("!%dH" % (len(b) // 2), b))
    s = (s >> 16) + (s & 0xFFFF)
    s += s >> 16
    return ~s & 0xFFFF


def main():
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    dst, dport, dur, rate = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
    u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    u.connect((dst, dport))
    src = u.getsockname()[0]
    u.close()
    s = socket.socket(socket.AF_INET, socket.SOCK_RAW, socket.IPPROTO_TCP)
    ps = socket.inet_aton(src) + socket.inet_aton(dst)
    fin = time.time() + dur
    n = 0
    espera = 1.0 / rate
    while time.time() < fin:
        sport = random.randint(1024, 65535)
        seq = random.randint(0, 0xFFFFFFFF)
        h = struct.pack("!HHIIBBHHH", sport, dport, seq, 0, 5 << 4, 0x02, 64240, 0, 0)
        c = suma(ps + struct.pack("!BBH", 0, socket.IPPROTO_TCP, len(h)) + h)
        h = h[:16] + struct.pack("!H", c) + h[18:]
        s.sendto(h, (dst, 0))
        n += 1
        time.sleep(espera)
    print(f"SYN enviados: {n} en {dur} s (~{n / dur:.0f} pps) desde {src}")


if __name__ == "__main__":
    main()
