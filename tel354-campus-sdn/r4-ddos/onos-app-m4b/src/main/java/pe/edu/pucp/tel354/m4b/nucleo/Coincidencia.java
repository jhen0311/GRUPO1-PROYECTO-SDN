package pe.edu.pucp.tel354.m4b.nucleo;

import java.util.Objects;

/**
 * Coincidencia IPv4 de una regla de permiso de la Tabla 1 (60 DNS, 100 por rol, 110 por curso), sin
 * dependencias de ONOS. La regla 120 de R4 es una copia de un permiso con el origen y el destino
 * reducidos a /32 y un meter: deja pasar exactamente lo mismo que el permiso, pero con tope de tasa.
 * Por eso nunca abre un destino, un protocolo o un puerto que la política no conceda.
 */
public final class Coincidencia {

    /** Prefijo de origen ("a.b.c.d/n") o null si el permiso no lo mira (regla 60). */
    public final String ipOrigen;
    /** Prefijo de destino; un permiso sin destino (regla 50, Internet) no se clona. */
    public final String ipDestino;
    /** Protocolo IP (6 TCP, 17 UDP) o null. */
    public final Integer proto;
    /** Puerto de destino TCP o UDP, o null. */
    public final Integer puerto;
    /** false si la regla tiene otros campos (VLAN, puerto de entrada...): no se clona. */
    public final boolean clonable;

    public Coincidencia(String ipOrigen, String ipDestino, Integer proto, Integer puerto, boolean clonable) {
        this.ipOrigen = ipOrigen;
        this.ipDestino = ipDestino;
        this.proto = proto;
        this.puerto = puerto;
        this.clonable = clonable;
    }

    /** El permiso deja pasar tráfico de {@code origen} hacia {@code destino} (IP sin prefijo). */
    public boolean permite(String origen, String destino) {
        return clonable && ipDestino != null && contiene(ipDestino, destino)
                && (ipOrigen == null || contiene(ipOrigen, origen));
    }

    /** Copia reducida al par (origen/32, destino/32), con el mismo protocolo y puerto. */
    public Coincidencia reducida(String origen, String destino) {
        return new Coincidencia(origen + "/32", destino + "/32", proto, puerto, true);
    }

    /** El permiso sigue cubriendo una regla 120 (para retirarla si la política cambió). */
    public boolean cubre(Coincidencia c) {
        return clonable && c.ipDestino != null && ipDestino != null && Objects.equals(proto, c.proto)
                && Objects.equals(puerto, c.puerto) && contienePrefijo(ipDestino, c.ipDestino)
                && (ipOrigen == null || (c.ipOrigen != null && contienePrefijo(ipOrigen, c.ipOrigen)));
    }

    /** IP de un prefijo /32 ("a.b.c.d/32" -> "a.b.c.d"). */
    public static String ip(String prefijo) {
        int i = prefijo == null ? -1 : prefijo.indexOf('/');
        return i < 0 ? prefijo : prefijo.substring(0, i);
    }

    /** IPv4 como entero sin signo (identificador de la cookie de las reglas 120 y 350). */
    public static long aEntero(String ip) {
        String[] o = ip.trim().split("\\.");
        if (o.length != 4) {
            throw new IllegalArgumentException("IPv4 inválida: " + ip);
        }
        long v = 0;
        for (String x : o) {
            int b = Integer.parseInt(x);
            if (b < 0 || b > 255) {
                throw new IllegalArgumentException("IPv4 inválida: " + ip);
            }
            v = (v << 8) | b;
        }
        return v;
    }

    static int largo(String prefijo) {
        int i = prefijo.indexOf('/');
        return i < 0 ? 32 : Integer.parseInt(prefijo.substring(i + 1).trim());
    }

    private static long mascara(int n) {
        return n == 0 ? 0 : (0xffffffffL << (32 - n)) & 0xffffffffL;
    }

    /** true si la IP está en el prefijo. */
    public static boolean contiene(String prefijo, String ip) {
        int n = largo(prefijo);
        long m = mascara(n);
        return (aEntero(ip(prefijo)) & m) == (aEntero(ip) & m);
    }

    /** true si el prefijo {@code chico} está dentro de {@code grande}. */
    public static boolean contienePrefijo(String grande, String chico) {
        return largo(chico) >= largo(grande) && contiene(grande, ip(chico));
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Coincidencia)) {
            return false;
        }
        Coincidencia c = (Coincidencia) o;
        return clonable == c.clonable && Objects.equals(ipOrigen, c.ipOrigen) && Objects.equals(ipDestino, c.ipDestino)
                && Objects.equals(proto, c.proto) && Objects.equals(puerto, c.puerto);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ipOrigen, ipDestino, proto, puerto, clonable);
    }

    @Override
    public String toString() {
        String l4 = proto == null ? "" : (proto == 6 ? " tcp" : proto == 17 ? " udp" : " proto " + proto)
                + (puerto == null ? "" : ":" + puerto);
        return (ipOrigen == null ? "*" : ipOrigen) + " -> " + (ipDestino == null ? "*" : ipDestino) + l4
                + (clonable ? "" : " (no clonable)");
    }
}
