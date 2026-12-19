package pe.edu.pucp.tel354.m4b.nucleo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Parámetros de M4b (network config "r4" de la app tel354.m4b; ejemplo en r4-ddos/config/r4-netcfg.json).
 * Los valores por defecto son los de la guía de R4 (sección 8): cambiarlos no requiere recompilar.
 *
 * <pre>
 *  víctima  θ = max(θ0, μ + k·σ) en pps y en Mb/s; alarma con c muestras seguidas sobre θ
 *  origen   sesión cuya tasa (regla 520) supera r_o mientras hay alarma -> regla 120 con meter L_o
 *  core     si tras e muestras más la víctima sigue sobre θ -> regla 350 con meter L_v (agregado)
 *  calma    q muestras bajo θ: se retira la 350; cada 120 se retira cuando su origen se calma o
 *           por idle_timeout en el propio switch
 * </pre>
 */
public final class Parametros {

    /** ACTIVO: instala las reglas 120 y 350. OBSERVACION: solo detecta y registra. */
    public String modo = "ACTIVO";
    /** Periodo de lectura de contadores (s). Debe ser >= flowPollFrequency de ONOS (5 s). */
    public int periodoSeg = 5;

    // Víctima (servidor): pisos θ0 y línea base EWMA
    public double victimaPps = 6000;
    public double victimaMbps = 30;
    public double k = 3.0;
    public double alfa = 0.2;
    /** Muestras de calentamiento: hasta entonces solo cuenta el piso θ0. */
    public int muestrasMinimas = 6;
    /** c: muestras seguidas sobre θ para declarar la alarma. */
    public int muestrasAlarma = 2;
    /**
     * γ (v10.6.1): una muestra bajo θ solo se aprende si no supera max(μ + k·σ, γ·θ0); si lo supera se
     * descarta (no es alarma: queda bajo θ). Evita que una subida en rampa (una muestra justo bajo θ0)
     * infle σ y la línea base acepte el ataque como normal. Negativo: se aprende todo (v10.6).
     */
    public double aprendizajeMax = 0.5;
    /** β (v10.6.1): techo del umbral adaptativo, θ ≤ β·θ0. Cero o negativo: sin techo (v10.6). */
    public double techo = 1.5;

    // Origen (sesión de usuario)
    public double origenPps = 2500;
    public double origenMbps = 10;
    /** L_o: meter por par (origen, víctima), en paquetes por segundo. */
    public int limiteOrigenPps = 1000;

    // Escalamiento y liberación
    /** e: muestras sobre θ ya en alarma antes de instalar la 350 en el core. */
    public int muestrasEscalar = 2;
    /** L_v: meter agregado hacia la víctima (regla 350), en paquetes por segundo. */
    public int limiteVictimaPps = 4000;
    /** q: muestras de calma para retirar la 350 o una 120. */
    public int muestrasCalma = 3;
    /** idle_timeout de las 120: el switch la retira si el origen deja de enviar a la víctima. */
    public int idleSeg = 30;

    /** Prefijos que se vigilan como víctimas (servidores). */
    public List<String> protegidos = new ArrayList<>(Arrays.asList("10.200.0.0/16"));
    /** Tope de entradas por switch si M5 (la reserva compartida) no está activo. */
    public int reservaLocal = 16;

    public boolean activo() {
        return "ACTIVO".equalsIgnoreCase(modo);
    }

    /** true si la IP cae en algún prefijo protegido. */
    public boolean protegida(String ip) {
        for (String p : protegidos) {
            if (Coincidencia.contiene(p, ip)) {
                return true;
            }
        }
        return false;
    }

    /** La tasa de un origen alcanza r_o (pps o Mb/s). */
    public boolean origenAlto(double pps, double mbps) {
        return pps >= origenPps || mbps >= origenMbps;
    }

    @Override
    public String toString() {
        return String.format("modo %s, T %d s, θ0 %.0f pps / %.0f Mb/s, k %.1f, α %.2f, γ %.2f, β %.1f, c %d, r_o %.0f pps / %.0f Mb/s,"
                             + " L_o %d pps, e %d, L_v %d pps, q %d, idle %d s, protegidos %s",
                             modo, periodoSeg, victimaPps, victimaMbps, k, alfa, aprendizajeMax, techo, muestrasAlarma, origenPps,
                             origenMbps, limiteOrigenPps, muestrasEscalar, limiteVictimaPps, muestrasCalma, idleSeg,
                             protegidos);
    }
}
