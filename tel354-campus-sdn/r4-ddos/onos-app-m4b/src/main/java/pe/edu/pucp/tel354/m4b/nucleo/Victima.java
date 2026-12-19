package pe.edu.pucp.tel354.m4b.nucleo;

/**
 * Estado de detección de un servidor protegido (víctima), sin dependencias de ONOS.
 *
 * <pre>
 *  NORMAL   --c muestras seguidas sobre θ-->  ALARMA      (se limitan los orígenes dominantes: 120)
 *  ALARMA   --e muestras más sobre θ------->  ESCALADA    (límite agregado en el core: 350)
 *  ALARMA o ESCALADA --q muestras bajo θ-->  NORMAL      (se retira la 350)
 * </pre>
 *
 * La línea base solo aprende de muestras bajo θ fuera de la alarma: el ataque no la contamina.
 * Desde la v10.6.1 descarta las muestras que saltan sobre max(μ + k·σ, γ·θ0) y θ tiene techo β·θ0:
 * una rampa no la arrastra.
 * La muestra es la tasa que ofrece la red hacia el servidor (reglas 200 y 350 del core, que
 * cuentan los paquetes antes del meter); lo que ya limitaron las 120 en el acceso no llega al core.
 */
public final class Victima {

    public enum Fase { NORMAL, ALARMA, ESCALADA }

    public enum Cambio { NINGUNO, ALARMA, ESCALAR, FIN }

    private final String ip;
    private final LineaBase pps = new LineaBase();
    private final LineaBase mbps = new LineaBase();
    private Fase fase = Fase.NORMAL;
    private int sobreSeguidas;
    private int sobreEnAlarma;
    private int calma;
    private long inicioMs;
    private long primeraSobreMs;
    private double ultimaPps;
    private double ultimaMbps;
    private double umbralPps;
    private double umbralMbps;
    private double picoPps;
    private double picoMbps;

    public Victima(String ip) {
        this.ip = ip;
    }

    /** Procesa una muestra y devuelve el cambio de fase que provoca. */
    public Cambio muestra(double xPps, double xMbps, long ahoraMs, Parametros p) {
        ultimaPps = xPps;
        ultimaMbps = xMbps;
        umbralPps = pps.umbral(p.victimaPps, p.k, p.muestrasMinimas, p.techo);
        umbralMbps = mbps.umbral(p.victimaMbps, p.k, p.muestrasMinimas, p.techo);
        boolean sobre = xPps > umbralPps || xMbps > umbralMbps;
        switch (fase) {
            case NORMAL:
                if (!sobre) {
                    sobreSeguidas = 0;
                    if (pps.aprende(xPps, p.victimaPps, p.k, p.aprendizajeMax)) {
                        pps.actualizar(xPps, p.alfa);
                    }
                    if (mbps.aprende(xMbps, p.victimaMbps, p.k, p.aprendizajeMax)) {
                        mbps.actualizar(xMbps, p.alfa);
                    }
                    return Cambio.NINGUNO;
                }
                sobreSeguidas++;
                if (sobreSeguidas == 1) {
                    primeraSobreMs = ahoraMs;
                }
                if (sobreSeguidas >= p.muestrasAlarma) {
                    fase = Fase.ALARMA;
                    inicioMs = ahoraMs;
                    sobreEnAlarma = 0;
                    calma = 0;
                    picoPps = xPps;
                    picoMbps = xMbps;
                    return Cambio.ALARMA;
                }
                return Cambio.NINGUNO;
            case ALARMA:
            case ESCALADA:
                picoPps = Math.max(picoPps, xPps);
                picoMbps = Math.max(picoMbps, xMbps);
                if (sobre) {
                    calma = 0;
                    sobreEnAlarma++;
                    if (fase == Fase.ALARMA && sobreEnAlarma >= p.muestrasEscalar) {
                        fase = Fase.ESCALADA;
                        return Cambio.ESCALAR;
                    }
                    return Cambio.NINGUNO;
                }
                calma++;
                if (calma >= p.muestrasCalma) {
                    reiniciar();
                    return Cambio.FIN;
                }
                return Cambio.NINGUNO;
            default:
                return Cambio.NINGUNO;
        }
    }

    /** Vuelve a NORMAL sin tocar la línea base (fin del ataque o liberación manual de TI). */
    public void reiniciar() {
        fase = Fase.NORMAL;
        sobreSeguidas = 0;
        sobreEnAlarma = 0;
        calma = 0;
    }

    /** Retoma una alarma que publicó la instancia anterior (reinicio de la app o cambio de master). */
    public void adoptarAlarma(long inicio) {
        if (fase == Fase.NORMAL) {
            fase = Fase.ALARMA;
            inicioMs = inicio;
            sobreEnAlarma = 0;
            calma = 0;
        }
    }

    /** Adopta una 350 ya presente en el switch (reinicio de la app o cambio de master). */
    public void adoptarEscalada(long ahoraMs) {
        if (fase != Fase.ESCALADA) {
            fase = Fase.ESCALADA;
            inicioMs = ahoraMs;
            calma = 0;
        }
    }

    public String ip() {
        return ip;
    }

    public Fase fase() {
        return fase;
    }

    public long inicioMs() {
        return inicioMs;
    }

    /** Instante de la primera de las c muestras seguidas sobre θ que dispararon la alarma. */
    public long primeraSobreMs() {
        return primeraSobreMs;
    }

    public double ultimaPps() {
        return ultimaPps;
    }

    public double ultimaMbps() {
        return ultimaMbps;
    }

    public double umbralPps() {
        return umbralPps;
    }

    public double umbralMbps() {
        return umbralMbps;
    }

    public double picoPps() {
        return picoPps;
    }

    public double picoMbps() {
        return picoMbps;
    }

    public LineaBase lineaPps() {
        return pps;
    }

    public LineaBase lineaMbps() {
        return mbps;
    }
}
