package pe.edu.pucp.tel354.m1.nucleo;

/**
 * Caso 1.5.1 del plan del LAB7: relay DHCP de M1 (Dhcp.haciaServidor / haciaCliente / leer), sin ONOS.
 * Ejecutar con scripts/probar_unitarias.sh
 */
public final class DhcpPrueba {

    private static int fallas;

    private static void verificar(boolean ok, String que) {
        System.out.println((ok ? "  OK    " : "  FALLA ") + que);
        if (!ok) {
            fallas++;
        }
    }

    /** DHCPDISCOVER de un cliente con opciones 53, una opción 82 falsa del propio cliente y END. */
    private static byte[] discover(byte hops, byte[] giaddr) {
        byte[] d = new byte[300];
        d[0] = 1; d[1] = 1; d[2] = 6; d[3] = hops;
        d[4] = 0x12; d[5] = 0x34; d[6] = 0x56; d[7] = 0x78;
        d[10] = (byte) 0x80;                                   // difusión
        System.arraycopy(giaddr, 0, d, 24, 4);
        byte[] mac = {(byte) 0xfa, 0x16, 0x3e, 0x01, 0x02, 0x03};
        System.arraycopy(mac, 0, d, 28, 6);
        System.arraycopy(Dhcp.COOKIE, 0, d, 236, 4);
        int i = 240;
        d[i++] = 53; d[i++] = 1; d[i++] = Dhcp.DISCOVER;
        d[i++] = 82; d[i++] = 3; d[i++] = 1; d[i++] = 1; d[i++] = 99;   // 82 inyectada por el cliente
        d[i] = (byte) 255;
        return d;
    }

    public static void main(String[] a) throws Exception {
        byte[] d = discover((byte) 0, new byte[4]);
        Dhcp.Mensaje m = Dhcp.leer(d);
        verificar(m != null && m.op == 1 && m.tipo == Dhcp.DISCOVER && m.difusion(), "leer: DISCOVER de cliente con difusión");
        verificar("fa:16:3e:01:02:03".equals(m.macCliente()), "leer: chaddr = fa:16:3e:01:02:03");

        byte[] s = Dhcp.haciaServidor(d, "172.16.0.10", 5, 1);         // pabellón 5, ALUMNO (k = 1)
        byte[] o82 = Dhcp.opcion(s, 82);
        verificar(o82 != null && o82.length == 6 && o82[0] == 1 && o82[2] == 5 && o82[3] == 2 && o82[5] == 1,
                  "opción 82 del relay: Circuit-ID = N (5), Remote-ID = k (1)");
        verificar(Dhcp.opcion(s, 53) != null && Dhcp.opcion(s, 53)[0] == Dhcp.DISCOVER, "conserva la opción 53");
        verificar("172.16.0.10".equals(Dhcp.ip(java.util.Arrays.copyOfRange(s, 24, 28))), "giaddr = 172.16.0.10");
        verificar(s[3] == 1, "hops + 1");
        verificar(s.length >= 300, "longitud mínima de BOOTP (300 bytes)");

        byte[] g = {10, 0, 0, 1};
        byte[] s2 = Dhcp.haciaServidor(discover((byte) 255, g), "172.16.0.10", 13, 7);
        verificar("10.0.0.1".equals(Dhcp.ip(java.util.Arrays.copyOfRange(s2, 24, 28))), "límite: giaddr previo se respeta");
        verificar((s2[3] & 0xff) == 255, "límite: hops = 255 no desborda");
        verificar(Dhcp.opcion(s2, 82)[2] == 13 && Dhcp.opcion(s2, 82)[5] == 7, "límite: pabellón 13 y CUARENTENA (k = 7)");

        byte[] c = Dhcp.haciaCliente(s);
        verificar(Dhcp.opcion(c, 82) == null, "respuesta al host sin opción 82");
        verificar(Dhcp.leer(new byte[100]) == null, "inválido: mensaje corto → null");
        byte[] sinCookie = discover((byte) 0, new byte[4]);
        sinCookie[236] = 0;
        verificar(Dhcp.leer(sinCookie) == null, "inválido: sin magic cookie → null");

        System.out.println(fallas == 0 ? "Todo OK" : fallas + " fallas");
        System.exit(fallas == 0 ? 0 : 1);
    }
}
