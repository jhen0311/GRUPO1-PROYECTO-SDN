package pe.edu.pucp.tel354.base;

import com.fasterxml.jackson.databind.JsonNode;
import org.onosproject.core.ApplicationId;
import org.onosproject.net.config.Config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Network config de tel354.base (clave "base"). La genera gen_base_netcfg.py desde el perfil de
 * despliegue. Lo que cambia con cada pabellón (dpid → pabellón) no está aquí: sale de la tabla
 * switch_acceso, así que agregar un switch no exige tocar esta configuración.
 *
 * Un solo core (slice del LAB5):
 * <pre>
 * {"apps": {"tel354.base": {"base": {
 *    "core": "of:00000000000000c1",
 *    "destinos": [{"prefijo": "10.200.0.0/16", "mac": "fa:16:3e:..", "puerto": 0}],
 *    "ctlPps": 10, "ctlRafaga": 10, "conciliarSeg": 30,
 *    "jdbcUrl": "...", "jdbcUsuario": "onos_m7", "jdbcClave": "m7-demo"}}}}
 * </pre>
 * puerto 0 = se descubre (el único puerto del core sin enlace).
 *
 * Dos cores (piloto del LAB6): "cores" reemplaza a "core" y "destinos".
 * <pre>
 *    "cores": [{"id": "of:00000000000000c1",
 *               "haciaCores": {"of:00000000000000c2": 2},
 *               "destinos": [{"prefijo": "10.200.0.0/16", "puerto": 2}, ...],
 *               "defecto": {"puerto": 4, "espejo": 5}}, ...]
 * </pre>
 * R5 (borde): si "defecto" trae "mac", el puerto es la WAN del core (puerto interno hacia el NAT
 * del propio switch) y la regla 190 reescribe la MAC de destino. Ese core acepta además
 * "bloqueo": ["203.0.113.7/32", ...], la lista de IP maliciosas que el borde corta en ambos sentidos.
 * Cada destino admite "mac" (se reescribe la MAC de destino) y "espejo" (copia hacia el IDS).
 * "haciaCores" fija el puerto hacia cada otro core (si falta, se toma del enlace descubierto).
 */
public class BaseConfig extends Config<ApplicationId> {

    public static final String CLAVE = "base";

    /** Destino fijo del core tal como viene en la configuración (puerto 0 = descubrir). */
    public static final class DestinoCfg {
        public final String prefijo;
        public final String mac;
        public final int puerto;
        public final int espejo;

        public DestinoCfg(String prefijo, String mac, int puerto) {
            this(prefijo, mac, puerto, 0);
        }

        public DestinoCfg(String prefijo, String mac, int puerto, int espejo) {
            this.prefijo = prefijo;
            this.mac = mac;
            this.puerto = puerto;
            this.espejo = espejo;
        }
    }

    /** Un core: sus destinos fijos, el puerto hacia cada otro core y la salida por defecto (o null). */
    public static final class CoreCfg {
        public final String id;
        public final List<DestinoCfg> destinos;
        public final Map<String, Integer> haciaCores;
        public final DestinoCfg defecto;
        /** R5: prefijos IPv4 bloqueados en el borde (vacía si no hay). */
        public final List<String> bloqueo;

        public CoreCfg(String id, List<DestinoCfg> destinos, Map<String, Integer> haciaCores, DestinoCfg defecto) {
            this(id, destinos, haciaCores, defecto, new ArrayList<>());
        }

        public CoreCfg(String id, List<DestinoCfg> destinos, Map<String, Integer> haciaCores, DestinoCfg defecto,
                       List<String> bloqueo) {
            this.id = id;
            this.destinos = destinos;
            this.haciaCores = haciaCores;
            this.defecto = defecto;
            this.bloqueo = bloqueo;
        }
    }

    public static final class Valores {
        public String core = "of:00000000000000c1";
        public List<DestinoCfg> destinos = new ArrayList<>();
        /** Cores (dos o más). Si la configuración no trae "cores", se arma uno con core y destinos. */
        public List<CoreCfg> cores = new ArrayList<>();

        /** Los cores a programar: "cores" o, si no hay, el core único de "core" y "destinos". */
        public List<CoreCfg> cores() {
            if (!cores.isEmpty()) {
                return cores;
            }
            List<CoreCfg> l = new ArrayList<>();
            l.add(new CoreCfg(core, destinos, new HashMap<>(), null));
            return l;
        }

        /** Meter ctl_P por puerto de host (pps y ráfaga); 0 = sin meters. */
        public int ctlPps = 10;
        public int ctlRafaga = 10;
        /** Periodo de la conciliación completa (relee switch_acceso). */
        public int conciliarSeg = 30;
        public String jdbcUrl = "jdbc:postgresql://10.200.3.12:5432/campus"
                + "?ssl=true&sslmode=verify-ca&sslrootcert=/etc/tel354/certs/ca.pem";
        public String jdbcUsuario = "onos_m7";
        public String jdbcClave = "m7-demo";
    }

    public Valores valores() {
        Valores d = new Valores();
        Valores v = new Valores();
        v.core = get("core", d.core);
        v.ctlPps = get("ctlPps", d.ctlPps);
        v.ctlRafaga = get("ctlRafaga", d.ctlRafaga);
        v.conciliarSeg = Math.max(5, get("conciliarSeg", d.conciliarSeg));
        v.jdbcUrl = get("jdbcUrl", d.jdbcUrl);
        v.jdbcUsuario = get("jdbcUsuario", d.jdbcUsuario);
        v.jdbcClave = get("jdbcClave", d.jdbcClave);
        v.destinos.addAll(destinos(object.path("destinos")));
        JsonNode cores = object.path("cores");
        if (cores.isArray()) {
            for (JsonNode c : cores) {
                Map<String, Integer> hacia = new HashMap<>();
                JsonNode h = c.path("haciaCores");
                for (Iterator<String> it = h.fieldNames(); it.hasNext(); ) {
                    String k = it.next();
                    hacia.put(k, h.path(k).asInt(0));
                }
                JsonNode def = c.path("defecto");
                DestinoCfg defecto = def.isObject() ? destino(def) : null;
                v.cores.add(new CoreCfg(c.path("id").asText(), destinos(c.path("destinos")), hacia, defecto,
                                        prefijos(c.path("bloqueo"))));
            }
        }
        return v;
    }

    private static List<DestinoCfg> destinos(JsonNode lista) {
        List<DestinoCfg> l = new ArrayList<>();
        if (lista.isArray()) {
            for (JsonNode x : lista) {
                l.add(destino(x));
            }
        }
        return l;
    }

    /** Prefijos IPv4 válidos de una lista (sin máscara = /32); los inválidos y repetidos se omiten. */
    static List<String> prefijos(JsonNode lista) {
        List<String> l = new ArrayList<>();
        if (!lista.isArray()) {
            return l;
        }
        for (JsonNode x : lista) {
            String p = x.asText("").trim();
            if (!p.contains("/")) {
                p = p + "/32";
            }
            if (p.matches("(\\d{1,3}\\.){3}\\d{1,3}/\\d{1,2}") && valido(p) && !l.contains(p)) {
                l.add(p);
            }
        }
        return l;
    }

    private static boolean valido(String p) {
        String[] a = p.split("/");
        for (String o : a[0].split("\\.")) {
            if (Integer.parseInt(o) > 255) {
                return false;
            }
        }
        return Integer.parseInt(a[1]) <= 32;
    }

    private static DestinoCfg destino(JsonNode x) {
        String prefijo = x.path("prefijo").asText("");
        return new DestinoCfg(prefijo.isEmpty() ? null : prefijo, x.path("mac").asText(""),
                              x.path("puerto").asInt(0), x.path("espejo").asInt(0));
    }
}
