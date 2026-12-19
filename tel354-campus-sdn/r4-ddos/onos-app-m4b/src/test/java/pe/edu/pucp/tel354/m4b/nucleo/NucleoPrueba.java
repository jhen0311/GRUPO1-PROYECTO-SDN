package pe.edu.pucp.tel354.m4b.nucleo;

/**
 * Prueba del núcleo de M4b sin ONOS ni Maven (solo javac): línea base, máquina de estados de la
 * víctima, contadores, copia de permisos y liberación de orígenes. Casos N1 a N13 de la guía de R4.
 * Ejecutar con r4-ddos/onos-app-m4b/probar_m4b.sh
 */
public final class NucleoPrueba {

    private static int fallos = 0;
    private static int total = 0;

    private static void verificar(String caso, Object obtenido, Object esperado) {
        total++;
        boolean ok = esperado.equals(obtenido);
        if (!ok) {
            fallos++;
        }
        System.out.printf("%-66s %-5s %s%n", caso, ok ? "OK" : "FALLA",
                          ok ? obtenido : obtenido + " (esperado " + esperado + ")");
    }

    /** n muestras iguales cada 5 s; devuelve el último cambio. */
    private static Victima.Cambio serie(Victima v, Parametros p, long[] t, int n, double pps, double mbps) {
        Victima.Cambio c = Victima.Cambio.NINGUNO;
        for (int i = 0; i < n; i++) {
            t[0] += 5000;
            Victima.Cambio x = v.muestra(pps, mbps, t[0], p);
            if (x != Victima.Cambio.NINGUNO) {
                c = x;
            }
        }
        return c;
    }

    public static void main(String[] a) {
        Parametros p = new Parametros();
        long[] t = {0};

        // N1: línea base y umbral
        LineaBase lb = new LineaBase();
        for (int i = 0; i < 10; i++) {
            lb.actualizar(100, p.alfa);
        }
        verificar("N1 línea base constante: μ = 100, σ = 0", Math.round(lb.media()) + "/" + Math.round(lb.desviacion()),
                  "100/0");
        verificar("N1 θ = max(θ0, μ + 3σ) = θ0 con tráfico bajo", lb.umbral(6000, 3, 6), 6000.0);
        LineaBase alta = new LineaBase();
        double[] serieAlta = {5000, 7000, 5000, 7000, 5000, 7000, 5000, 7000, 5000, 7000, 5000, 7000};
        for (double x : serieAlta) {
            alta.actualizar(x, p.alfa);
        }
        double th = alta.umbral(6000, 3, 6);
        verificar("N1 θ adaptativo sube sobre θ0 con tráfico alto y variable", th > 6000 && th < 12000, true);
        LineaBase fria = new LineaBase();
        fria.actualizar(50000, p.alfa);
        verificar("N1 en calentamiento (n < 6) solo cuenta θ0", fria.umbral(6000, 3, 6), 6000.0);

        // N2: inundación de un origen, mitigada en el acceso
        Victima v = new Victima("10.200.1.10");
        serie(v, p, t, 10, 40, 0.3);
        verificar("N2 tráfico normal: fase NORMAL", v.fase(), Victima.Fase.NORMAL);
        verificar("N2 primera muestra sobre θ: aún sin alarma (c = 2)", v.muestra(20000, 9.6, t[0] += 5000, p),
                  Victima.Cambio.NINGUNO);
        long primera = t[0];
        verificar("N2 segunda muestra sobre θ: ALARMA", v.muestra(20000, 9.6, t[0] += 5000, p), Victima.Cambio.ALARMA);
        verificar("N2 primeraSobreMs = instante de la primera muestra", v.primeraSobreMs(), primera);
        double mu = v.lineaPps().media();
        verificar("N2 tras la 120 (1 000 pps), dos muestras: sigue en ALARMA", serie(v, p, t, 2, 1000, 0.5),
                  Victima.Cambio.NINGUNO);
        verificar("N2 tercera muestra bajo θ: FIN (q = 3)", v.muestra(1000, 0.5, t[0] += 5000, p), Victima.Cambio.FIN);
        verificar("N2 el ataque no contaminó la línea base", v.lineaPps().media(), mu);

        // N3: pico legítimo de una sola muestra
        Victima pico = new Victima("10.200.1.10");
        serie(pico, p, t, 10, 40, 0.3);
        pico.muestra(9000, 50, t[0] += 5000, p);
        verificar("N3 pico de una muestra no dispara la alarma", serie(pico, p, t, 3, 40, 0.3), Victima.Cambio.NINGUNO);

        // N4: ataque distribuido (ningún origen dominante): escala a la 350
        Victima d = new Victima("10.200.1.10");
        serie(d, p, t, 10, 40, 0.3);
        verificar("N4 alarma con 8 000 pps de cuatro orígenes", serie(d, p, t, 2, 8000, 3.8), Victima.Cambio.ALARMA);
        verificar("N4 una muestra más sobre θ: aún no escala (e = 2)", d.muestra(8000, 3.8, t[0] += 5000, p),
                  Victima.Cambio.NINGUNO);
        verificar("N4 segunda muestra sobre θ en alarma: ESCALAR", d.muestra(8000, 3.8, t[0] += 5000, p),
                  Victima.Cambio.ESCALAR);
        verificar("N4 con la 350 (cuenta lo ofrecido) sigue ESCALADA", serie(d, p, t, 4, 8000, 3.8),
                  Victima.Cambio.NINGUNO);
        verificar("N4 fase ESCALADA", d.fase(), Victima.Fase.ESCALADA);
        verificar("N4 fin del ataque: FIN tras 3 muestras de calma", serie(d, p, t, 3, 40, 0.3), Victima.Cambio.FIN);
        verificar("N4 vuelve a NORMAL", d.fase(), Victima.Fase.NORMAL);

        // N5: volumétrico por ancho de banda (pocos pps, paquetes grandes)
        Victima bw = new Victima("10.200.0.14");
        serie(bw, p, t, 10, 30, 0.1);
        verificar("N5 4 000 pps de 1 200 B (39 Mb/s > 30): ALARMA por Mb/s", serie(bw, p, t, 2, 4000, 39.3),
                  Victima.Cambio.ALARMA);

        // N6: una muestra bajo θ en medio de la alarma no la termina
        Victima osc = new Victima("10.200.1.10");
        serie(osc, p, t, 10, 40, 0.3);
        serie(osc, p, t, 2, 20000, 9.6);
        osc.muestra(100, 0.1, t[0] += 5000, p);
        osc.muestra(100, 0.1, t[0] += 5000, p);
        osc.muestra(20000, 9.6, t[0] += 5000, p);
        verificar("N6 dos de calma y vuelve el ataque: sigue en ALARMA", osc.fase(), Victima.Fase.ALARMA);
        verificar("N6 la calma se reinició: dos muestras bajo θ no bastan", serie(osc, p, t, 2, 100, 0.1),
                  Victima.Cambio.NINGUNO);
        verificar("N6 la tercera sí termina la alarma", osc.muestra(100, 0.1, t[0] += 5000, p), Victima.Cambio.FIN);

        // N7: contador
        Contador c = new Contador();
        verificar("N7 primera lectura: sin tasa", c.leer(1000, 64000, 10_000) == null, true);
        verificar("N7 misma lectura de ONOS (mismo lastSeen): sin tasa", c.leer(1000, 64000, 10_000) == null, true);
        double[] r = c.leer(101_000, 64000 + 100_000 * 60L, 15_000);
        verificar("N7 100 000 paquetes de 60 B en 5 s: 20 000 pps", Math.round(r[0]), 20000L);
        verificar("N7 ... y 9,6 Mb/s", Math.round(r[1] * 10), 96L);
        double[] reinicio = c.leer(500, 30000, 20_000);
        verificar("N7 contador que baja (regla reinstalada): cuenta desde cero", Math.round(reinicio[0]), 100L);

        // N8: copia de permisos (la 120 no abre nada que la política no conceda)
        Coincidencia rol = new Coincidencia("10.16.16.0/20", "10.200.1.10/32", 6, 443, true);
        verificar("N8 permiso 100 del rol (10.16.16.0/20 -> S-RECURSOS tcp:443) cubre a 10.16.17.13",
                  rol.permite("10.16.17.13", "10.200.1.10"), true);
        verificar("N8 ... no cubre a otro rol (10.16.33.13)", rol.permite("10.16.33.13", "10.200.1.10"), false);
        verificar("N8 ... no cubre otro servidor", rol.permite("10.16.17.13", "10.200.2.10"), false);
        Coincidencia clon = rol.reducida("10.16.17.13", "10.200.1.10");
        verificar("N8 copia reducida", clon.toString(), "10.16.17.13/32 -> 10.200.1.10/32 tcp:443");
        verificar("N8 el permiso cubre su copia", rol.cubre(clon), true);
        Coincidencia otroPuerto = new Coincidencia("10.16.16.0/20", "10.200.1.10/32", 6, 8443, true);
        verificar("N8 un permiso de otro puerto no cubre la copia (política cambiada)", otroPuerto.cubre(clon), false);
        Coincidencia dns = new Coincidencia(null, "10.200.0.14/32", 17, 53, true);
        verificar("N8 regla 60 (DNS, sin origen) cubre a cualquier sesión", dns.permite("10.16.18.20", "10.200.0.14"),
                  true);
        verificar("N8 copia de la 60 lleva origen /32", dns.reducida("10.16.18.20", "10.200.0.14").ipOrigen,
                  "10.16.18.20/32");
        Coincidencia internet = new Coincidencia(null, null, null, null, true);
        verificar("N8 regla 50 (Internet, sin destino) no se copia", internet.permite("10.16.17.13", "10.200.1.10"),
                  false);
        Coincidencia conVlan = new Coincidencia("10.16.16.0/20", "10.200.1.10/32", 6, 443, false);
        verificar("N8 regla con otros campos (VLAN) no se copia", conVlan.permite("10.16.17.13", "10.200.1.10"), false);
        Coincidencia curso = new Coincidencia("10.16.17.13/32", "10.200.2.10/32", 6, 8000, true);
        verificar("N8 110 por curso cubre solo a su sesión", curso.permite("10.16.17.14", "10.200.2.10"), false);

        // N9: prefijos
        verificar("N9 10.200.0.0/16 protege a 10.200.3.12", Coincidencia.contiene("10.200.0.0/16", "10.200.3.12"), true);
        verificar("N9 10.200.0.0/16 no protege a 172.16.0.13", Coincidencia.contiene("10.200.0.0/16", "172.16.0.13"),
                  false);
        verificar("N9 /32 dentro de /20", Coincidencia.contienePrefijo("10.16.16.0/20", "10.16.31.255/32"), true);
        verificar("N9 /16 no está dentro de /20", Coincidencia.contienePrefijo("10.16.16.0/20", "10.16.0.0/16"), false);
        verificar("N9 IPv4 como entero (cookie)", Coincidencia.aEntero("10.16.17.13"), 0x0a10110dL);
        verificar("N9 Parametros.protegida", p.protegida("10.200.1.10") && !p.protegida("1.0.0.1"), true);

        // N10: liberación gradual de un origen
        Origen o = new Origen();
        verificar("N10 origen sobre r_o (20 000 pps hacia la víctima): no se libera", o.muestra(20000, 9.6, p), false);
        verificar("N10 una muestra bajo r_o no basta", o.muestra(10, 0, p), false);
        o.muestra(10, 0, p);
        verificar("N10 tercera muestra de calma: se libera", o.muestra(10, 0, p), true);
        verificar("N10 ... y no es falso positivo (sí atacaba)", o.vioAlto(), true);
        Origen fp = new Origen();
        fp.muestra(5, 0, p);
        fp.muestra(5, 0, p);
        verificar("N10 copia que nunca vio r_o: se libera tras q muestras", fp.muestra(5, 0, p), true);
        verificar("N10 ... y cuenta como falso positivo de atribución", fp.vioAlto(), false);

        // N11: modo y umbral por origen
        verificar("N11 r_o por pps", p.origenAlto(2500, 0.1), true);
        verificar("N11 r_o por Mb/s", p.origenAlto(900, 12), true);
        verificar("N11 bajo r_o", p.origenAlto(900, 1), false);
        p.modo = "observacion";
        verificar("N11 OBSERVACION no es activo", p.activo(), false);

        // N12: reinicio manual (tel354:r4-liberar)
        Victima m = new Victima("10.200.1.10");
        serie(m, p, t, 10, 40, 0.3);
        serie(m, p, t, 2, 20000, 9.6);
        m.reiniciar();
        verificar("N12 liberar vuelve a NORMAL; si el ataque sigue, se redetecta en c muestras",
                  serie(m, p, t, 2, 20000, 9.6), Victima.Cambio.ALARMA);

        // N13: evasión por rampa (prueba C1 del slice, v10.6.1). Base limpia, una muestra justo bajo θ0
        // (arranque desfasado de los emisores) y luego el ataque completo de 8 100 pps.
        p.modo = "ACTIVO";
        Victima sin = new Victima("10.200.1.10");
        Parametros v106 = new Parametros();
        v106.aprendizajeMax = -1;
        v106.techo = 0;
        serie(sin, v106, t, 50, 0, 0);
        sin.muestra(5900, 2.8, t[0] += 5000, v106);
        verificar("N13 v10.6 (sin tope): la rampa 5 900 -> 8 100 se aprende, sin alarma",
                  serie(sin, v106, t, 12, 8100, 3.9), Victima.Cambio.NINGUNO);
        verificar("N13 v10.6: θ queda sobre el ataque (> 8 100 pps)", sin.umbralPps() > 8100, true);
        Victima con = new Victima("10.200.1.10");
        serie(con, p, t, 50, 0, 0);
        con.muestra(5900, 2.8, t[0] += 5000, p);
        verificar("N13 v10.6.1: tras la muestra de 5 900, θ sigue en θ0", con.umbralPps(), 6000.0);
        verificar("N13 v10.6.1: la rampa 5 900 -> 8 100 da ALARMA", serie(con, p, t, 2, 8100, 3.9),
                  Victima.Cambio.ALARMA);
        verificar("N13 v10.6.1: dos muestras más: ESCALAR (350)", serie(con, p, t, 2, 8100, 3.9),
                  Victima.Cambio.ESCALAR);
        Victima esc = new Victima("10.200.1.10");
        serie(esc, p, t, 50, 0, 0);
        serie(esc, p, t, 2, 3000, 1.4);
        serie(esc, p, t, 2, 5900, 2.8);
        verificar("N13 v10.6.1: escalera 3 000 -> 5 900 -> 8 100 también da ALARMA",
                  serie(esc, p, t, 2, 8100, 3.9), Victima.Cambio.ALARMA);
        Victima leg = new Victima("10.200.1.10");
        serie(leg, p, t, 60, 40, 0.3);
        verificar("N13 v10.6.1: tráfico legítimo bajo (40 pps) se aprende igual que en v10.6",
                  Math.round(leg.lineaPps().media()), 40L);
        Victima var = new Victima("10.200.1.10");
        boolean alarma = false;
        for (int i = 0; i < 60; i++) {
            alarma |= var.muestra(i % 2 == 0 ? 2000 : 4000, 1.5, t[0] += 5000, p) != Victima.Cambio.NINGUNO;
        }
        verificar("N13 v10.6.1: legítimo variable 2 000-4 000 pps: sin alarma", alarma, false);
        Victima inf = new Victima("10.200.1.10");
        serie(inf, p, t, 50, 0, 0);
        double maxTh = 0;
        for (int i = 0; i < 2000; i++) {
            LineaBase b = inf.lineaPps();
            double x = Math.min(Math.max(b.media() + 3 * b.desviacion(), 3000), inf.umbralPps() - 1);
            inf.muestra(x, 1, t[0] += 5000, p);
            maxTh = Math.max(maxTh, inf.umbralPps());
        }
        verificar("N13 v10.6.1: atacante que conoce μ y σ: θ nunca pasa de β·θ0 = 9 000", maxTh <= 9000, true);
        Parametros sinTecho = new Parametros();
        sinTecho.techo = 0;
        LineaBase alto = new LineaBase();
        for (double x : serieAlta) {
            alto.actualizar(x, p.alfa);
        }
        verificar("N13 techo: el θ adaptativo de N1 queda en ≤ 9 000",
                  alto.umbral(6000, 3, 6, p.techo) <= 9000 && alto.umbral(6000, 3, 6, sinTecho.techo) > 6000, true);

        System.out.printf("%nResultado: %d de %d verificaciones pasan%s%n", total - fallos, total,
                          fallos == 0 ? "" : " (" + fallos + " fallan)");
        System.exit(fallos == 0 ? 0 : 1);
    }
}
