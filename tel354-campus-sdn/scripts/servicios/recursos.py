#!/usr/bin/env python3
"""
Levanta un servicio TCP por cada fila de la tabla `recurso` (AVZ07, Tabla 23),
en la IP y el puerto del diseño. Corre en el host svc, que tiene esas IP como alias, o en S-RECURSOS y S-CURSOS
(cada VM levanta los de sus IP y omite los de la otra).

- puertos web (443, 8443, 8181, 8000, 80): responde HTTP 200 con el nombre del recurso
- puerto 22: envía un banner tipo SSH (si el sshd del sistema ya lo ocupa, lo atiende él)
- otros (p. ej. 5432 y 5433 de las BD de recursos): envía una línea con el nombre del recurso
La BD real del modelo (10.200.3.12:5432) no se toca: es PostgreSQL.

v10 (C1): una IP por servidor (S-RECURSOS 10.200.1.10, S-CURSOS 10.200.2.10); el recurso se
distingue por el puerto. Cada conexión deja una línea de acceso (hora UTC, origen, recurso y
destino) en la salida estándar, que con systemd-run queda en el journal:
  [acceso] 2026-11-29T15:04:05Z 10.16.17.13:51234 -> Biblioteca (HTTPS) 10.200.1.10:8443
Ver: journalctl -u tel354-recursos --no-pager | grep acceso

Uso (dentro de svc): python3 scripts/servicios/recursos.py --json /run/tel354_recursos.json
"""
import argparse, errno, json, socket, threading, time

WEB = {80, 443, 8000, 8080, 8181, 8443}

def atender(srv, nombre, ip, puerto):
    while True:
        c, addr = srv.accept()
        print(f"[acceso] {time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())} {addr[0]}:{addr[1]} -> {nombre} {ip}:{puerto}",
              flush=True)
        try:
            c.settimeout(2)
            if puerto in WEB:
                try:
                    c.recv(1024)
                except socket.timeout:
                    pass
                cuerpo = f"{nombre}\n".encode()
                c.sendall(b"HTTP/1.0 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\n"
                          + f"Content-Length: {len(cuerpo)}\r\n\r\n".encode() + cuerpo)
            elif puerto == 22:
                c.sendall(f"SSH-2.0-TEL354-demo {nombre}\r\n".encode())
            else:
                c.sendall(f"{nombre}\n".encode())
        except OSError:
            pass
        finally:
            c.close()

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", default="/run/tel354_recursos.json",
                    help="exportación de la tabla recurso (la genera start_services.sh)")
    a = ap.parse_args()
    filas = [(r["nombre"], r["ip"], r["protocolo"], r["puerto"]) for r in json.load(open(a.json))]
    hilos = 0
    for nombre, ip, proto, puerto in filas:
        if proto != "TCP":
            print(f"[omitido] {nombre}: solo se simulan servicios TCP")
            continue
        s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            s.bind((ip, puerto))
        except OSError as e:
            if e.errno == errno.EADDRNOTAVAIL:      # la IP es de otra VM (S-RECURSOS o S-CURSOS)
                print(f"[otra VM] {nombre} {ip}:{puerto}")
            elif e.errno == errno.EADDRINUSE and puerto == 22:
                print(f"[sshd] {nombre} {ip}:{puerto}: lo atiende el sshd del sistema")
            else:
                print(f"[error] {nombre} {ip}:{puerto}: {e}")
            continue
        s.listen(16)
        threading.Thread(target=atender, args=(s, nombre, ip, puerto), daemon=True).start()
        hilos += 1
        print(f"[ok] {nombre:28} {ip}:{puerto}/{proto}")
    print(f"{hilos} servicios de recursos activos")
    threading.Event().wait()

if __name__ == "__main__":
    main()
