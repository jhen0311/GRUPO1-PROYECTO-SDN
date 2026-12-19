package pe.edu.pucp.tel354.m4b.nucleo;

/**
 * Tasa de una regla a partir de dos lecturas de sus contadores (paquetes, bytes) y del instante en
 * que ONOS trajo cada lectura (FlowEntry.lastSeen). Es la misma técnica de M3: se lee el almacén de
 * ONOS, que ya sondea los switches, sin enviar mensajes OpenFlow propios.
 */
public final class Contador {

    private long paquetes = -1;
    private long bytes;
    private long visto;

    /**
     * Registra una lectura.
     *
     * @return {pps, Mb/s} desde la lectura anterior, o null si es la primera o si ONOS aún no trajo
     *         estadísticas nuevas (mismo lastSeen)
     */
    public double[] leer(long paq, long b, long vistoMs) {
        if (paquetes >= 0 && vistoMs == visto) {
            return null;
        }
        double[] r = null;
        if (paquetes >= 0 && vistoMs > visto) {
            // Si el contador bajó, la regla se reinstaló: se cuenta desde cero.
            long dp = paq >= paquetes ? paq - paquetes : paq;
            long db = b >= bytes ? b - bytes : b;
            double dt = (vistoMs - visto) / 1000.0;
            r = new double[]{dp / dt, db * 8.0 / dt / 1e6};
        }
        paquetes = paq;
        bytes = b;
        visto = vistoMs;
        return r;
    }
}
