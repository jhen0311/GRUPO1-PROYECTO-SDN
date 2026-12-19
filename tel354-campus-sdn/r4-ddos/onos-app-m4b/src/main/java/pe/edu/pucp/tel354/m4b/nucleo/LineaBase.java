package pe.edu.pucp.tel354.m4b.nucleo;

/**
 * Línea base de una tasa con media y varianza móviles exponenciales (EWMA; Finch, 2009):
 *
 * <pre>
 *  δ = x − μ ;  μ ← μ + α·δ ;  σ² ← (1 − α)·(σ² + α·δ²)
 *  θ = max(θ0, μ + k·σ)            (solo θ0 mientras n < muestrasMinimas)
 * </pre>
 *
 * Desde la v10.6.1 (hallazgo de la prueba C1 de R4): sin más, una sola muestra x justo bajo θ0 deja
 * θ ≈ 1,4·x desde una base en cero, y un ataque que sube en rampa termina aprendido como normal. Por eso
 * la víctima solo aprende x si {@link #aprende} (x ≤ max(μ + k·σ, γ·θ0)) y θ tiene techo β·θ0.
 *
 * Con k = 3, la desigualdad de Cantelli acota la probabilidad de que una muestra normal supere
 * μ + 3σ en 1/(1 + 3²) = 10 %, sin suponer ninguna distribución (el mismo criterio de los umbrales
 * de R3). Exigir c = 2 muestras seguidas la baja a cerca de 1 % si las muestras son independientes.
 */
public final class LineaBase {

    private double mu;
    private double var;
    private int n;

    public void actualizar(double x, double alfa) {
        if (n == 0) {
            mu = x;
            var = 0;
        } else {
            double d = x - mu;
            mu += alfa * d;
            var = (1 - alfa) * (var + alfa * d * d);
        }
        n++;
    }

    public double umbral(double piso, double k, int minimas) {
        if (n < minimas) {
            return piso;
        }
        return Math.max(piso, mu + k * Math.sqrt(var));
    }

    /** Umbral con techo β·θ0 (v10.6.1); β ≤ 0 deja el umbral sin techo. */
    public double umbral(double piso, double k, int minimas, double beta) {
        double u = umbral(piso, k, minimas);
        return beta > 0 ? Math.min(u, beta * piso) : u;
    }

    /** v10.6.1: la muestra x bajo θ se aprende solo si x ≤ max(μ + k·σ, γ·θ0); γ negativo aprende todo. */
    public boolean aprende(double x, double piso, double k, double gamma) {
        return gamma < 0 || x <= Math.max(mu + k * Math.sqrt(var), gamma * piso);
    }

    public double media() {
        return mu;
    }

    public double desviacion() {
        return Math.sqrt(var);
    }

    public int muestras() {
        return n;
    }
}
