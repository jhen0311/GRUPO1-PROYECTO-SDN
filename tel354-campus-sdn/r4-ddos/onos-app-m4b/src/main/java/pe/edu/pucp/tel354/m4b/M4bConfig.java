package pe.edu.pucp.tel354.m4b;

import com.fasterxml.jackson.databind.JsonNode;
import org.onosproject.core.ApplicationId;
import org.onosproject.net.config.Config;
import pe.edu.pucp.tel354.m4b.nucleo.Parametros;

/**
 * Network config de M4b: clave "r4" de la app tel354.m4b (ejemplo en r4-ddos/config/r4-netcfg.json).
 * Cada campo ausente toma el valor por defecto de {@link Parametros}.
 */
public class M4bConfig extends Config<ApplicationId> {

    public static final String CLAVE = "r4";

    public Parametros valores() {
        Parametros d = new Parametros();
        Parametros v = new Parametros();
        v.modo = get("modo", d.modo).toUpperCase();
        v.periodoSeg = Math.max(1, get("periodoSeg", d.periodoSeg));
        v.victimaPps = get("victimaPps", d.victimaPps);
        v.victimaMbps = get("victimaMbps", d.victimaMbps);
        v.k = get("k", d.k);
        v.alfa = get("alfa", d.alfa);
        v.aprendizajeMax = get("aprendizajeMax", d.aprendizajeMax);
        v.techo = get("techo", d.techo);
        v.muestrasMinimas = get("muestrasMinimas", d.muestrasMinimas);
        v.muestrasAlarma = Math.max(1, get("muestrasAlarma", d.muestrasAlarma));
        v.origenPps = get("origenPps", d.origenPps);
        v.origenMbps = get("origenMbps", d.origenMbps);
        v.limiteOrigenPps = Math.max(1, get("limiteOrigenPps", d.limiteOrigenPps));
        v.muestrasEscalar = Math.max(1, get("muestrasEscalar", d.muestrasEscalar));
        v.limiteVictimaPps = Math.max(1, get("limiteVictimaPps", d.limiteVictimaPps));
        v.muestrasCalma = Math.max(1, get("muestrasCalma", d.muestrasCalma));
        v.idleSeg = Math.max(1, get("idleSeg", d.idleSeg));
        v.reservaLocal = Math.max(0, get("reservaLocal", d.reservaLocal));
        JsonNode lista = object.path("protegidos");
        if (lista.isArray() && lista.size() > 0) {
            v.protegidos.clear();
            for (JsonNode p : lista) {
                v.protegidos.add(p.asText());
            }
        }
        return v;
    }
}
