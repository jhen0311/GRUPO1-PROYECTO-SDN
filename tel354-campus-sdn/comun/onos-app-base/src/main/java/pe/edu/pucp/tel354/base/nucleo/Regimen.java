package pe.edu.pucp.tel354.base.nucleo;

import pe.edu.pucp.tel354.api.Pipeline;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Reglas que M7 y M8 deben tener en cada switch (las mismas de base_auto.py sin la Tabla 1, que es
 * de M2). Funciones puras: dado el rol y los puertos del switch, devuelven el conjunto deseado.
 *
 * <pre>
 * Acceso (pabellón N)
 *   M7  T0 900  EAPOL -> controlador
 *       T0 800  in_port=p, ARP -> meter ctl_P(p), controlador      (una por puerto de host)
 *       T0 600  in_port=uplink -> Tabla 2
 *       T0  10  drop
 *   M8  T2 200  VLAN presente, IPv4 a 10.200.0.0/16 -> pop VLAN, uplink
 *       T2 180  VLAN presente, IPv4 -> pop VLAN, uplink
 * Core
 *   M8  210  VLAN 100+N, IPv4 -> puerto de N                       (por pabellón)
 *       210  VLAN 999, IPv4 a 10.16.(112+N).0/24 -> puerto de N
 *       205  sin VLAN, IPv4 a 10.16.(112+N).0/24 -> push VLAN 999, puerto de N
 *       200  sin VLAN, IPv4 a 10.16.(16k+N).0/24 -> push VLAN 100+N, puerto de N  (k = 1..6)
 *       200  IPv4 al prefijo de un destino fijo -> [MAC], su puerto [+ espejo al IDS]
 *       190  resto de IPv4 -> salida por defecto [MAC] [+ espejo]   (solo con dos cores)
 *         0  drop
 * Borde (R5, solo en el core con salida a Internet, es decir, con MAC en la salida por defecto)
 *   M8  220  in_port=WAN, IPv4 desde una IP de la lista -> solo copia al IDS (o drop)   (L reglas)
 *       195  IPv4 hacia una IP de la lista -> solo copia al IDS (o drop)                (L reglas)
 * </pre>
 *
 * Con H puertos de host, P pabellones y D destinos fijos:
 * acceso = H + 5 reglas y H meters; core = 9P + D + 1 reglas (+1 con salida por defecto). El
 * borde de R5 suma 2L reglas en el core con salida a Internet (L = IP bloqueadas). Con dos
 * cores, cada core tiene las 9 reglas de todos los pabellones: las de un pabellón que cuelga del
 * otro core salen por el enlace entre cores.
 *
 * v10 (C2): las reglas que hacen push VLAN (205 y las 200 de pools) exigen trama sin VLAN. Así, como
 * máximo hay una etiqueta en el core por construcción, sin depender de que las 210 (mayor
 * prioridad) atrapen antes lo etiquetado: una trama con una VLAN desconocida no cumple ninguna y
 * termina en la 190 o en el drop. El número de reglas no cambia.
 */
public final class Regimen {

    public static final int ETH_IPV4 = 0x0800;
    public static final int ETH_ARP = 0x0806;
    public static final int ETH_EAPOL = 0x888e;

    // Prioridades del core (M8)
    public static final int P_CORE_TRANSITO = 210;
    public static final int P_CORE_CUARENTENA = 205;
    public static final int P_CORE_RETORNO = 200;
    /** Salida por defecto del core (resto de IPv4): Internet en CORE1, hacia CORE1 en CORE2. */
    public static final int P_CORE_SALIDA = 190;
    public static final int P_CORE_DEFECTO = 0;

    // Borde (R5). La 220 va sobre la 210 y las 200 de retorno, que no miran el puerto de entrada.
    /** Lo que entra por la WAN desde una IP de la lista de bloqueo. */
    public static final int P_BORDE_ENTRANTE = 220;
    /** Lo que sale hacia una IP de la lista de bloqueo (sobre la 190). */
    public static final int P_BORDE_SALIENTE = 195;
    /** Tope de la lista de bloqueo en OpenFlow: 2L reglas en el core (análisis de R5). */
    public static final int BLOQUEO_MAX = 256;

    /** El plan 10.16.(16k+N).0/24 deja N entre 1 y 15 dentro del /20 de cada rol (v10.4). */
    public static final int PABELLON_MAX = 15;

    /**
     * Destino fijo del core: prefijo, MAC que se reescribe (o null), puerto ya resuelto y, si lo hay,
     * puerto espejo hacia el IDS (0 = sin copia). Con prefijo null es la salida por defecto (190).
     */
    public static final class Destino {
        public final String prefijo;
        public final String mac;
        public final int puerto;
        public final int espejo;

        public Destino(String prefijo, String mac, int puerto) {
            this(prefijo, mac, puerto, 0);
        }

        public Destino(String prefijo, String mac, int puerto, int espejo) {
            this.prefijo = prefijo;
            this.mac = mac;
            this.puerto = puerto;
            this.espejo = espejo;
        }
    }

    private Regimen() {
    }

    /**
     * Switch de acceso. Sin uplink conocido (aún no hay enlace con el core) solo se instalan las
     * reglas que no dependen de puertos: 900 y 10.
     */
    public static List<Regla> acceso(int uplink, Collection<Integer> hosts) {
        List<Regla> r = new ArrayList<>();
        r.add(new Regla(Regla.Modulo.M7, Pipeline.T_ADMISION, Pipeline.P_EAPOL, 0, 0)
                      .eth(ETH_EAPOL).salir(Regla.CONTROLADOR));
        r.add(new Regla(Regla.Modulo.M7, Pipeline.T_ADMISION, Pipeline.P_DEFECTO_T0, 0, 0));
        if (uplink <= 0) {
            return r;
        }
        for (int p : hosts) {
            r.add(new Regla(Regla.Modulo.M7, Pipeline.T_ADMISION, Pipeline.P_ARP, p, 0)
                          .enPuerto(p).eth(ETH_ARP).meter(p).salir(Regla.CONTROLADOR));
        }
        r.add(new Regla(Regla.Modulo.M7, Pipeline.T_ADMISION, Pipeline.P_UPLINK, 0, 0)
                      .enPuerto(uplink).tabla(Pipeline.T_ENTREGA));
        r.add(new Regla(Regla.Modulo.M8, Pipeline.T_ENTREGA, Pipeline.P_HOST_IP, 0, 0)
                      .conVlan(Regla.VLAN_PRESENTE).eth(ETH_IPV4).haciaIp("10.200.0.0/16").pop().salir(uplink));
        r.add(new Regla(Regla.Modulo.M8, Pipeline.T_ENTREGA, Pipeline.P_SALIDA_T2, 0, 0)
                      .conVlan(Regla.VLAN_PRESENTE).eth(ETH_IPV4).pop().salir(uplink));
        return r;
    }

    /**
     * Switch core. {@code pabellones}: número de pabellón → puerto del core hacia su switch de
     * acceso (solo los que ya tienen enlace). Los pabellones fuera de 1..15 se ignoran.
     */
    public static List<Regla> core(Map<Integer, Integer> pabellones, List<Destino> destinos) {
        return core(pabellones, destinos, null);
    }

    /**
     * Core con salida por defecto (topología de dos cores): {@code defecto} lleva el resto de IPv4 a
     * Internet (CORE1, con copia del edge al IDS) o hacia el otro core (CORE2). Con null no se instala.
     */
    public static List<Regla> core(Map<Integer, Integer> pabellones, List<Destino> destinos, Destino defecto) {
        return core(pabellones, destinos, defecto, null);
    }

    /**
     * Core con salida por defecto y borde de R5. Si la salida por defecto lleva MAC (es el puerto WAN
     * hacia el NAT del propio switch, no el enlace con otro core), se agregan las reglas del borde:
     * por cada prefijo de {@code bloqueo}, la 195 (salida hacia él) y la 220 (entrada desde él). Las dos llevan
     * el paquete solo al puerto espejo: no pasa, pero el IDS lo ve y M4a puede atribuirlo a la sesión.
     * Sin espejo, descartan. La lista se corta en {@link #BLOQUEO_MAX}.
     */
    public static List<Regla> core(Map<Integer, Integer> pabellones, List<Destino> destinos, Destino defecto,
                                   List<String> bloqueo) {
        List<Regla> r = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : pabellones.entrySet()) {
            int n = e.getKey();
            int p = e.getValue();
            if (n < 1 || n > PABELLON_MAX || p <= 0) {
                continue;
            }
            int vlan = 100 + n;                                        // Pipeline.vlanPabellon(n)
            String cuarentena = "10.16." + (16 * Pipeline.K_CUARENTENA + n) + ".0/24";
            r.add(new Regla(Regla.Modulo.M8, 0, P_CORE_TRANSITO, n, 0).conVlan(vlan).eth(ETH_IPV4).salir(p));
            r.add(new Regla(Regla.Modulo.M8, 0, P_CORE_TRANSITO, n, 1).conVlan(Pipeline.VLAN_CUARENTENA)
                          .eth(ETH_IPV4).haciaIp(cuarentena).salir(p));
            r.add(new Regla(Regla.Modulo.M8, 0, P_CORE_CUARENTENA, n, 0).conVlan(Regla.VLAN_NINGUNA).eth(ETH_IPV4)
                          .haciaIp(cuarentena).push(Pipeline.VLAN_CUARENTENA).salir(p));
            for (int k = 1; k < Pipeline.K_CUARENTENA; k++) {
                r.add(new Regla(Regla.Modulo.M8, 0, P_CORE_RETORNO, n, k).conVlan(Regla.VLAN_NINGUNA).eth(ETH_IPV4)
                              .haciaIp("10.16." + (16 * k + n) + ".0/24").push(vlan).salir(p));
            }
        }
        for (int i = 0; i < destinos.size(); i++) {
            Destino d = destinos.get(i);
            if (d.puerto <= 0) {
                continue;
            }
            Regla x = new Regla(Regla.Modulo.M8, 0, P_CORE_RETORNO, 0, i).eth(ETH_IPV4).haciaIp(d.prefijo);
            if (d.mac != null && !d.mac.isEmpty()) {
                x.mac(d.mac);
            }
            x.salir(d.puerto);
            if (d.espejo > 0) {
                x.espejo(d.espejo);
            }
            r.add(x);
        }
        if (defecto != null && defecto.puerto > 0) {
            Regla x = new Regla(Regla.Modulo.M8, 0, P_CORE_SALIDA, 0, 0).eth(ETH_IPV4);
            if (defecto.mac != null && !defecto.mac.isEmpty()) {
                x.mac(defecto.mac);                    // R5: MAC del puerto WAN (el NAT del switch)
            }
            x.salir(defecto.puerto);
            if (defecto.espejo > 0) {
                x.espejo(defecto.espejo);
            }
            r.add(x);
            if (defecto.mac != null && !defecto.mac.isEmpty()) {
                r.addAll(borde(defecto, bloqueo));
            }
        }
        r.add(new Regla(Regla.Modulo.M8, 0, P_CORE_DEFECTO, 0, 0));
        return r;
    }

    /** Reglas del borde de R5 (ver {@link #core(Map, List, Destino, List)}). */
    static List<Regla> borde(Destino wan, List<String> bloqueo) {
        List<Regla> r = new ArrayList<>();
        if (bloqueo == null) {
            return r;
        }
        int n = Math.min(bloqueo.size(), BLOQUEO_MAX);
        for (int i = 0; i < n; i++) {
            String p = bloqueo.get(i);
            Regla sale = new Regla(Regla.Modulo.M8, 0, P_BORDE_SALIENTE, i >> 8, i & 0xff).eth(ETH_IPV4).haciaIp(p);
            Regla entra = new Regla(Regla.Modulo.M8, 0, P_BORDE_ENTRANTE, i >> 8, i & 0xff).enPuerto(wan.puerto)
                                  .eth(ETH_IPV4).desdeIp(p);
            if (wan.espejo > 0) {
                sale.salir(wan.espejo);               // solo la copia al IDS: no sale a Internet
                entra.salir(wan.espejo);
            }
            r.add(sale);
            r.add(entra);
        }
        return r;
    }
}
