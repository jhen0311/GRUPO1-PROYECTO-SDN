package pe.edu.pucp.tel354.m2.nucleo;

import pe.edu.pucp.tel354.api.Pipeline;

import java.util.ArrayList;
import java.util.List;

/**
 * Casos 2.1.1 (R2-01), 2.1.2 (R2-02) y 2.2.1 (R2-03) del plan del LAB7, sin ONOS.
 * Matriz del piloto (03_seed_demo.sql). Ejecutar con scripts/probar_unitarias.sh
 */
public final class R2Prueba {

    private static int fallas;

    private static void verificar(boolean ok, String que) {
        System.out.println((ok ? "  OK    " : "  FALLA ") + que);
        if (!ok) {
            fallas++;
        }
    }

    public static void main(String[] a) {
        List<Politica.Permiso> p = new ArrayList<>();
        p.add(new Politica.Permiso(1, "ALUMNO", 16, 1, "10.200.1.10", "TCP", 443));
        p.add(new Politica.Permiso(3, "DOCENTE", 48, 1, "10.200.1.10", "TCP", 443));
        p.add(new Politica.Permiso(3, "DOCENTE", 48, 8, "10.200.1.30", "TCP", 5432));
        p.add(new Politica.Permiso(4, "ADMINISTRATIVO", 64, 9, "10.200.1.40", "TCP", 5432));
        p.add(new Politica.Permiso(5, "TI", 80, 10, "10.200.0.5", "TCP", 22));       // gestión (consola de TI)
        Politica pol = new Politica(p, new ArrayList<>(), 0);
        int gestion = Politica.ipv4("10.200.0.5");

        System.out.println("2.1.1 · R2-01");
        verificar(pol.decidir(80, 1, gestion, Politica.TCP, 22) == Politica.Decision.ROL, "TI → gestión 10.200.0.5:22: PERMIT (ROL)");
        verificar(pol.decidir(48, 2, gestion, Politica.TCP, 22) == Politica.Decision.NINGUNA, "Docente → gestión: DENY (NINGUNA)");

        System.out.println("2.1.2 · R2-02");
        verificar(pol.decidir(96, 3, gestion, Politica.TCP, 22) == Politica.Decision.NINGUNA, "INVITADO (sin filas en la matriz): DENY");
        verificar(pol.decidir(0, 3, gestion, Politica.TCP, 22) == Politica.Decision.NINGUNA, "rol inexistente (octeto 0): DENY");
        verificar(pol.decidir(80, 1, Politica.ipv4("10.200.9.9"), Politica.TCP, 22) == Politica.Decision.NINGUNA,
                  "recurso fuera del inventario (10.200.9.9): DENY");
        verificar(pol.decidir(80, 1, gestion, Politica.TCP, 2222) == Politica.Decision.NINGUNA, "puerto no inventariado: DENY");
        boolean excepcion = false;
        try {
            Politica.ipv4("10.200.1");
        } catch (IllegalArgumentException e) {
            excepcion = true;
        }
        verificar(excepcion, "IP mal formada en la matriz: IllegalArgumentException (no se carga)");

        System.out.println("2.2.1 · R2-03");
        List<ReglaT1> t1 = Tabla1.reglas(pol, "10.200.0.14");
        ReglaT1 permiso = null;
        for (ReglaT1 r : t1) {
            if (r.prioridad == 100 && "10.16.80.0/20".equals(r.ipOrigen) && "10.200.0.5/32".equals(r.ipDestino)) {
                permiso = r;
            }
        }
        verificar(permiso != null && permiso.irATabla == 2 && permiso.proto == Politica.TCP && permiso.puertoDestino == 22,
                  "permiso: T1 prio 100, src 10.16.80.0/20, dst 10.200.0.5/32 tcp:22 → goto 2");
        verificar(Pipeline.P_DENEGADO > Pipeline.P_PERMISO && Pipeline.P_CONTENCION > Pipeline.P_DENEGADO,
                  "denegación sobre el mismo tráfico gana: 300 (contención) > 150 (DROP) > 100 (permiso)");
        verificar(Pipeline.P_CAPTURA < Pipeline.P_PERMISO, "lo no permitido cae en la captura 55, por debajo del permiso");
        verificar(Pipeline.HARD_DENEGADO_SEG == 8, "DROP 150 con hard_timeout de 8 s");

        System.out.println(fallas == 0 ? "Todo OK" : fallas + " fallas");
        System.exit(fallas == 0 ? 0 : 1);
    }
}
