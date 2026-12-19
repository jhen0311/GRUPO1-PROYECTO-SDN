package pe.edu.pucp.tel354.m4b.nucleo;

/**
 * Liberación gradual de un par (origen, víctima) limitado con reglas 120, sin dependencias de ONOS.
 * La tasa es la que el origen ofrece hacia la víctima: el contador de la 120 cuenta los paquetes
 * antes del meter, así que se ve aunque el meter descarte el exceso.
 *
 * <p>Se retira tras q muestras seguidas bajo r_o. Si el origen deja de enviar del todo, el switch
 * retira la 120 antes, por idle_timeout. Si ninguna muestra llegó a r_o, la atribución fue errónea
 * (el origen enviaba mucho, pero a otro destino): se cuenta como falso positivo de atribución.
 */
public final class Origen {

    private int calma;
    private int muestras;
    private boolean vioAlto;
    private double ultimaPps;
    private double ultimaMbps;

    /** @return true si ya se puede retirar el límite */
    public boolean muestra(double pps, double mbps, Parametros p) {
        ultimaPps = pps;
        ultimaMbps = mbps;
        muestras++;
        if (p.origenAlto(pps, mbps)) {
            vioAlto = true;
            calma = 0;
            return false;
        }
        calma++;
        return calma >= p.muestrasCalma;
    }

    /** Alguna muestra del par alcanzó r_o: el origen sí atacaba a esta víctima. */
    public boolean vioAlto() {
        return vioAlto;
    }

    public int muestras() {
        return muestras;
    }

    public int calma() {
        return calma;
    }

    public double ultimaPps() {
        return ultimaPps;
    }

    public double ultimaMbps() {
        return ultimaMbps;
    }
}
