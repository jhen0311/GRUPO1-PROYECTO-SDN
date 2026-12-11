# pruebas · Generador de ataques

`ataque.py` (Scapy, en las Kali) genera los ataques de R3 a un ritmo controlado:

```bash
python3 ataque.py puertos --destino 10.200.1.10 --puertos 20-35 --tasa 2       # ESCANEO_PUERTOS
python3 ataque.py red --destinos 10.200.1.31-45 --puerto 22 --tasa 2           # ESCANEO_RED
python3 ataque.py reiterado --destino 10.200.1.10 --puerto 5432 --intentos 30 --intervalo 9
python3 ataque.py ip-falsa --destino 10.200.1.10 --puerto 443 --ip-falsa 10.16.17.77
python3 ataque.py arp-falso --ip-falsa 10.16.16.1                              # suplantación del gateway
```

Requiere una sesión abierta con `login.sh`. Al terminar, descartar el incidente de prueba en M5.
