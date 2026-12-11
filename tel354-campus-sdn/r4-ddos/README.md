# r4-ddos · R4: DDoS de fuerza bruta

**No implementado** (R4 no es requisito del Grupo 01). El diseño le reserva su lugar para que la solución no quede expuesta:

- Los meters `ctl_P` (10 pps por puerto) y `captura` (50 pps por switch) y el techo de Packet-In de cada switch ya acotan lo que sube al controlador.
- El pipeline reserva las reglas 910 (EAPOL), 120 (limitación por atacante) y 350 (core), con la cookie 0x07 de M5, y comparte con R3 la reserva de 96 entradas por switch.
- Falta M4b: detectar el aumento de tasa con los contadores de M3 y liberar la limitación de forma gradual.
