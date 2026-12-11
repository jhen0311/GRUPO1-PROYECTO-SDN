# r5-perimetral · R5: seguridad perimetral

**No implementado** (R5 no es requisito del Grupo 01). Lo que ya existe y lo que falta:

- Suricata recibe la copia del borde (SW-C1) y de los servidores (SW-C2), y sus alertas entran a M4a (`../r3-ataques-encubiertos/ids`).
- Falta la salida a Internet en el slice, las reglas de bloqueo del borde en M8 (listas de IP y dominios maliciosos) y el descarte del tráfico entrante no solicitado hacia 10.0.0.0/8 y 172.16.0.0/16.
