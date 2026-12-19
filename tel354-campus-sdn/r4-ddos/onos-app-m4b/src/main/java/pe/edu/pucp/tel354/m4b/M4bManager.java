package pe.edu.pucp.tel354.m4b;

import org.onlab.packet.Ethernet;
import org.onlab.packet.Ip4Address;
import org.onlab.packet.Ip4Prefix;
import org.onlab.packet.IpPrefix;
import org.onlab.packet.TpPort;
import org.onosproject.app.ApplicationService;
import org.onosproject.app.ApplicationState;
import org.onosproject.cluster.ClusterService;
import org.onosproject.core.ApplicationId;
import org.onosproject.core.CoreService;
import org.onosproject.mastership.MastershipService;
import org.onosproject.net.Device;
import org.onosproject.net.DeviceId;
import org.onosproject.net.config.ConfigFactory;
import org.onosproject.net.config.NetworkConfigEvent;
import org.onosproject.net.config.NetworkConfigListener;
import org.onosproject.net.config.NetworkConfigRegistry;
import org.onosproject.net.config.basics.SubjectFactories;
import org.onosproject.net.device.DeviceService;
import org.onosproject.net.flow.DefaultFlowRule;
import org.onosproject.net.flow.DefaultTrafficSelector;
import org.onosproject.net.flow.DefaultTrafficTreatment;
import org.onosproject.net.flow.FlowEntry;
import org.onosproject.net.flow.FlowRule;
import org.onosproject.net.flow.FlowRuleEvent;
import org.onosproject.net.flow.FlowRuleListener;
import org.onosproject.net.flow.FlowRuleOperations;
import org.onosproject.net.flow.FlowRuleOperationsContext;
import org.onosproject.net.flow.FlowRuleService;
import org.onosproject.net.flow.TrafficSelector;
import org.onosproject.net.flow.TrafficTreatment;
import org.onosproject.net.flow.criteria.Criterion;
import org.onosproject.net.flow.criteria.IPCriterion;
import org.onosproject.net.flow.criteria.IPProtocolCriterion;
import org.onosproject.net.flow.criteria.TcpPortCriterion;
import org.onosproject.net.flow.criteria.UdpPortCriterion;
import org.onosproject.net.flow.instructions.Instruction;
import org.onosproject.net.flow.instructions.Instructions;
import org.onosproject.net.flow.instructions.L2ModificationInstruction;
import org.onosproject.net.meter.Band;
import org.onosproject.net.meter.DefaultBand;
import org.onosproject.net.meter.DefaultMeterRequest;
import org.onosproject.net.meter.Meter;
import org.onosproject.net.meter.MeterCellId;
import org.onosproject.net.meter.MeterId;
import org.onosproject.net.meter.MeterRequest;
import org.onosproject.net.meter.MeterService;
import org.onosproject.net.meter.MeterState;
import org.onosproject.store.serializers.KryoNamespaces;
import org.onosproject.store.service.ConsistentMap;
import org.onosproject.store.service.MapEvent;
import org.onosproject.store.service.MapEventListener;
import org.onosproject.store.service.Serializer;
import org.onosproject.store.service.StorageService;
import org.onosproject.store.service.Versioned;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pe.edu.pucp.tel354.api.Cookies;
import pe.edu.pucp.tel354.api.Pipeline;
import pe.edu.pucp.tel354.api.r3.MitigationReserveService;
import pe.edu.pucp.tel354.api.r3.Requisito;
import pe.edu.pucp.tel354.api.sesion.SesionInfo;
import pe.edu.pucp.tel354.api.sesion.SessionEvent;
import pe.edu.pucp.tel354.api.sesion.SessionListener;
import pe.edu.pucp.tel354.api.sesion.SessionService;
import pe.edu.pucp.tel354.m4b.nucleo.Coincidencia;
import pe.edu.pucp.tel354.m4b.nucleo.Contador;
import pe.edu.pucp.tel354.m4b.nucleo.Origen;
import pe.edu.pucp.tel354.m4b.nucleo.Parametros;
import pe.edu.pucp.tel354.m4b.nucleo.Victima;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * M4b · Detección y mitigación de DDoS de fuerza bruta en la intranet (R4), para ONOS 2.7 en clúster.
 *
 * <p>Cada P segundos lee, del almacén de ONOS (como M3: sin mensajes OpenFlow propios), los
 * contadores de tres tipos de regla en los switches de los que esta instancia es master:
 * <ul>
 *   <li>core, regla 200 de M8 que entrega a un servidor protegido (la que reescribe la MAC): tasa
 *       hacia la víctima; con ella se decide la alarma (θ = max(θ0, μ + kσ), c muestras);</li>
 *   <li>acceso, regla 520 de M1 de cada sesión: tasa que envía cada usuario (origen);</li>
 *   <li>sus propias reglas 120 y 350: tasa que siguen ofreciendo los orígenes ya limitados.</li>
 * </ul>
 *
 * <p>Mitigación en dos escalones, sin tocar las reglas de los demás módulos:
 * <ol>
 *   <li>120 (Tabla 1 del acceso): copia del permiso (60, 100 o 110) que lleva al origen hacia la
 *       víctima, reducida a origen/32 y víctima/32, con un meter de L_o pps. Mismo efecto que el
 *       permiso, con tope de tasa: no abre nada que la política no conceda. idle_timeout: el switch
 *       la retira cuando el origen deja de enviar.</li>
 *   <li>350 (core): si la víctima sigue sobre θ (ataque distribuido, sin un origen dominante), copia
 *       de la regla 200 hacia el servidor con un meter de L_v pps.</li>
 * </ol>
 *
 * <p>Clúster: la instancia master del core que entrega a la víctima decide la alarma y la publica en
 * un mapa del clúster; la master de cada switch de acceso limita a sus propias sesiones. Así cada
 * meter lo crea la instancia master de su switch, como hacen M2, M5 y tel354.base.
 *
 * <p>Usa la reserva de mitigación compartida con R3 (Requisito.R4) si M5 está activo; si no, un
 * tope local. M1 (sesiones) y M5 (reserva) son opcionales: M4b no los declara en onos.app.requires,
 * así que reinstalar tel354.base, M1 o M5 no lo retira.
 */
@Component(immediate = true, service = M4bServicio.class)
public class M4bManager implements M4bServicio {

    public static final String APP = "tel354.m4b";
    private static final String APP_M1 = "tel354.m1";
    /** Regla del core que entrega a un servidor (M8: Regimen.P_CORE_RETORNO). */
    static final int P_ENTREGA_CORE = 200;
    /** Límite agregado hacia una víctima en el core (R4). */
    public static final int P_LIMITE_CORE = 350;
    /** Meters listos por switch para no esperar su creación durante el ataque. */
    private static final int POOL_ACCESO = 2;
    private static final int POOL_CORE = 1;
    /** Espera máxima a que el switch confirme un meter nuevo (la misma de M2 y tel354.base). */
    private static final long ESPERA_METER_MS = 1000;
    /** Margen para que una regla recién pedida aparezca en el almacén. */
    private static final long GRACIA_MS = 3000;
    private static final int BITACORA = 300;
    private static final String LIBERAR = "liberar:";
    private static final DateTimeFormatter HORA =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    private final Logger log = LoggerFactory.getLogger(getClass());

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected CoreService coreService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected ApplicationService applicationService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected FlowRuleService flowRuleService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected MeterService meterService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected DeviceService deviceService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected MastershipService mastershipService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected ClusterService clusterService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected StorageService storageService;

    @Reference(cardinality = ReferenceCardinality.MANDATORY)
    protected NetworkConfigRegistry netcfg;

    /** M1 y M5 son opcionales: M4b funciona sin ellos y los toma en caliente. */
    private volatile SessionService sessionService;
    private volatile MitigationReserveService reservaServicio;

    private ApplicationId appId;
    private String nodo = "?";
    private volatile Parametros cfg = new Parametros();
    private ScheduledExecutorService hilo;
    private ScheduledFuture<?> tarea;
    private int periodoProgramado;
    /** IP de la víctima -> "inicioMs;pps;Mbps;FASE;θpps;θMbps" (lo escribe la master del core). */
    private ConsistentMap<String, String> alarmas;
    /** "modo" y "liberar:‹ip›" -> ms (pedidos de TI desde la consola). */
    private ConsistentMap<String, String> estado;
    private volatile long ultimoCicloMs;
    private volatile long ultimoCicloInicio;
    private volatile ApplicationId appM1;

    // Estado de esta instancia: solo lo toca el hilo "m4b"
    private final Map<String, VictimaLocal> victimas = new TreeMap<>();
    private final Map<String, Par> pares = new TreeMap<>();
    private final Map<String, SesionLocal> sesiones = new HashMap<>();
    private final Map<DeviceId, List<Permiso>> permisos = new HashMap<>();
    private final Map<DeviceId, Integer> propiasPorSwitch = new HashMap<>();
    private final Map<String, Deque<MeterId>> pool = new HashMap<>();
    private final Map<String, Long> pedidos = new HashMap<>();
    private final Set<String> avisados = new HashSet<>();
    private final Map<String, Long> liberadas = new HashMap<>();
    private final Deque<String> bitacora = new ConcurrentLinkedDeque<>();

    private final SessionListener oyenteSesiones = e -> {
        if (e.type() == SessionEvent.Type.SESSION_CLOSED) {
            Ip4Address ip = e.ip() != null ? e.ip() : e.subject().ip();
            if (ip != null) {
                enCola(() -> sesionCerrada(ip.toString()));
            }
        }
    };
    private final FlowRuleListener oyenteReglas = e -> {
        if (e.type() == FlowRuleEvent.Type.RULE_REMOVED && appId != null && e.subject().appId() == appId.id()) {
            FlowRule r = e.subject();
            enCola(() -> reglaRetirada(r));
        }
    };
    private final MapEventListener<String, String> oyenteAlarmas = e -> {
        if (e.type() != MapEvent.Type.REMOVE) {
            try {
                mitigarOrigenes();           // ya corre en el hilo de M4b (executor del oyente)
            } catch (Exception ex) {
                log.warn("M4b: error al atender una alarma", ex);
            }
        }
    };
    private final NetworkConfigListener oyenteConfig = new NetworkConfigListener() {
        @Override
        public void event(NetworkConfigEvent e) {
            if (e.configClass() == M4bConfig.class) {
                enCola(M4bManager.this::configurar);
            }
        }
    };

    private final ConfigFactory<ApplicationId, M4bConfig> fabrica =
            new ConfigFactory<ApplicationId, M4bConfig>(SubjectFactories.APP_SUBJECT_FACTORY,
                                                        M4bConfig.class, M4bConfig.CLAVE) {
                @Override
                public M4bConfig createConfig() {
                    return new M4bConfig();
                }
            };

    // ------------------------------------------------------------------ estado interno

    /** Servidor protegido cuyo core tiene a esta instancia como master. */
    private static final class VictimaLocal {
        final Victima v;
        DeviceId core;
        /** Reglas 200 del core hacia el servidor (de M8), por cookie. */
        final Map<Long, FlowEntry> base = new LinkedHashMap<>();
        /** Reglas 350 de R4 (pedidas por esta instancia o adoptadas tras un reinicio). */
        final Map<Long, FlowRule> limite = new LinkedHashMap<>();
        final Map<Long, Contador> contadores = new HashMap<>();
        MeterId meter;
        long escaladaMs;
        /** Aún no se revisó si la instancia anterior dejó una alarma publicada. */
        boolean nueva = true;

        VictimaLocal(String ip) {
            v = new Victima(ip);
        }

        Contador contador(long cookie) {
            return contadores.computeIfAbsent(cookie, c -> new Contador());
        }
    }

    /** Par (origen, víctima) limitado con reglas 120 en el switch de acceso del origen. */
    private static final class Par {
        final String origen;
        final String victima;
        final DeviceId sw;
        final Map<Long, FlowRule> reglas = new LinkedHashMap<>();
        final Map<Long, Contador> contadores = new HashMap<>();
        final Origen estado = new Origen();
        MeterId meter;
        String usuario = "?";
        long alarmaMs;
        long pedidoMs;
        long instaladoMs;
        double[] muestra;

        Par(String origen, String victima, DeviceId sw) {
            this.origen = origen;
            this.victima = victima;
            this.sw = sw;
        }

        String clave() {
            return origen + ">" + victima;
        }
    }

    /** Sesión vista en una regla 520 de un switch de acceso de esta instancia. */
    private static final class SesionLocal {
        final String ip;
        final Contador contador = new Contador();
        DeviceId sw;
        long sesionId;
        double[] tasa;
        long tasaMs;

        SesionLocal(String ip) {
            this.ip = ip;
        }
    }

    /** Regla de permiso de la Tabla 1 (60, 100 o 110) que puede clonarse como 120. */
    private static final class Permiso {
        final Coincidencia c;

        Permiso(Coincidencia c) {
            this.c = c;
        }
    }

    // ------------------------------------------------------------- dependencias opcionales

    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC,
            unbind = "unbindSessionService")
    protected void bindSessionService(SessionService s) {
        sessionService = s;
        s.addListener(oyenteSesiones);
        log.info("M4b: suscrito a SessionClosed (M1)");
    }

    protected void unbindSessionService(SessionService s) {
        s.removeListener(oyenteSesiones);
        if (sessionService == s) {
            sessionService = null;
        }
    }

    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC,
            unbind = "unbindReserva")
    protected void bindReserva(MitigationReserveService s) {
        reservaServicio = s;
        log.info("M4b: usa la reserva de mitigación compartida con R3 (M5)");
    }

    protected void unbindReserva(MitigationReserveService s) {
        if (reservaServicio == s) {
            reservaServicio = null;
        }
    }

    // ------------------------------------------------------------------ ciclo de vida

    @Activate
    protected void activate() {
        appId = coreService.registerApplication(APP);
        nodo = clusterService.getLocalNode().id().toString();
        hilo = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "m4b");
            t.setDaemon(true);
            return t;
        });
        Serializer ser = Serializer.using(KryoNamespaces.API);
        alarmas = storageService.<String, String>consistentMapBuilder()
                .withName("tel354-m4b-alarmas").withSerializer(ser).build();
        estado = storageService.<String, String>consistentMapBuilder()
                .withName("tel354-m4b-estado").withSerializer(ser).build();
        netcfg.registerConfigFactory(fabrica);
        netcfg.addListener(oyenteConfig);
        flowRuleService.addListener(oyenteReglas);
        alarmas.addListener(oyenteAlarmas, hilo);
        enCola(this::configurar);
        log.info("M4b iniciado en {} (appId {})", nodo, appId.id());
    }

    @Deactivate
    protected void deactivate() {
        boolean appDesactivada = applicationService.getState(appId) != ApplicationState.ACTIVE;
        netcfg.removeListener(oyenteConfig);
        flowRuleService.removeListener(oyenteReglas);
        alarmas.removeListener(oyenteAlarmas);
        SessionService s = sessionService;
        if (s != null) {
            s.removeListener(oyenteSesiones);
        }
        if (tarea != null) {
            tarea.cancel(false);
        }
        if (appDesactivada) {
            // Desactivar M4b retira sus reglas, sus meters y su parte de la reserva
            enHilo(() -> {
                retirarTodoLocal();
                return null;
            }, null);
        }
        hilo.shutdownNow();
        netcfg.unregisterConfigFactory(fabrica);
        log.info("M4b detenido en {} ({})", nodo, appDesactivada ? "app desactivada" : "instancia apagada");
    }

    private void configurar() {
        M4bConfig c = netcfg.getConfig(appId, M4bConfig.class);
        cfg = c != null ? c.valores() : new Parametros();
        estado.putIfAbsent("modo", cfg.modo);
        if (tarea == null || periodoProgramado != cfg.periodoSeg) {
            if (tarea != null) {
                tarea.cancel(false);
            }
            periodoProgramado = cfg.periodoSeg;
            tarea = hilo.scheduleWithFixedDelay(this::ciclo, cfg.periodoSeg, cfg.periodoSeg, TimeUnit.SECONDS);
        }
        log.info("M4b: {} (modo del clúster: {})", cfg, modo());
    }

    // ------------------------------------------------------------------ ciclo de lectura

    private void ciclo() {
        long t0 = ahora();
        ultimoCicloInicio = t0;
        try {
            Parametros p = cfg;
            procesarLiberaciones(t0);
            appM1 = coreService.getAppId(APP_M1);
            Map<String, double[]> muestras = new HashMap<>();
            Set<String> victimasVistas = new HashSet<>();
            Set<String> sesionesVistas = new HashSet<>();
            Set<String> paresVistos = new HashSet<>();
            Set<DeviceId> leidos = new HashSet<>();
            for (Device dev : deviceService.getAvailableDevices()) {
                DeviceId d = dev.id();
                if (!mastershipService.isLocalMaster(d)) {
                    continue;
                }
                leidos.add(d);
                List<FlowEntry> propias = new ArrayList<>();
                List<Permiso> perms = new ArrayList<>();
                for (FlowEntry e : flowRuleService.getFlowEntries(d)) {
                    if (!vigente(e)) {
                        continue;
                    }
                    if (e.appId() == appId.id()) {
                        propias.add(e);
                        continue;
                    }
                    String v = victimaDe(e, p);
                    if (v != null) {
                        victimasVistas.add(v);
                        VictimaLocal vl = victimas.computeIfAbsent(v, VictimaLocal::new);
                        vl.core = d;
                        vl.base.put(e.id().value(), e);
                        sumar(muestras, v, vl.contador(e.id().value()).leer(e.packets(), e.bytes(), e.lastSeen()));
                        continue;
                    }
                    if (esBinding(e)) {
                        String ip = ipDe(e.selector(), Criterion.Type.IPV4_SRC);
                        if (ip != null) {
                            sesionesVistas.add(ip);
                            SesionLocal s = sesiones.computeIfAbsent(ip, SesionLocal::new);
                            s.sw = d;
                            s.sesionId = Cookies.id(e.id().value());
                            double[] r = s.contador.leer(e.packets(), e.bytes(), e.lastSeen());
                            if (r != null) {
                                s.tasa = r;
                                s.tasaMs = t0;
                            }
                        }
                        continue;
                    }
                    if (e.tableId() == Pipeline.T_AUTORIZACION && esPermiso(e)) {
                        Coincidencia c = coincidencia(e.selector());
                        if (c.clonable && c.ipDestino != null) {
                            perms.add(new Permiso(c));
                        }
                    }
                }
                permisos.put(d, perms);
                for (FlowEntry e : propias) {
                    if (e.priority() == P_LIMITE_CORE) {
                        String v = adoptar350(d, e, muestras, t0);
                        if (v != null) {
                            victimasVistas.add(v);
                        }
                    } else if (e.priority() == Pipeline.P_LIMITE_R4) {
                        String k = adoptar120(d, e, t0);
                        if (k != null) {
                            paresVistos.add(k);
                        }
                    }
                }
                propiasPorSwitch.put(d, propias.size());
                conciliarReserva(d, propias.size());
            }
            permisos.keySet().retainAll(leidos);
            propiasPorSwitch.keySet().retainAll(leidos);
            sesiones.keySet().retainAll(sesionesVistas);
            olvidarVictimas(victimasVistas);
            evaluarVictimas(muestras, t0);
            olvidarParesSinReglas(paresVistos, t0);
            mitigarOrigenes();
            mantenerPares(leidos, t0);
            if (modoActivo()) {
                reponerPool(leidos, t0);
            }
            recolectarMeters(leidos, t0);
        } catch (Exception ex) {
            log.warn("M4b: error en el ciclo de lectura", ex);
        }
        ultimoCicloMs = ahora() - t0;
    }

    private static boolean vigente(FlowEntry e) {
        return e.state() != FlowEntry.FlowEntryState.PENDING_REMOVE && e.state() != FlowEntry.FlowEntryState.REMOVED
                && e.state() != FlowEntry.FlowEntryState.FAILED;
    }

    private static void sumar(Map<String, double[]> m, String ip, double[] r) {
        if (r == null) {
            return;
        }
        double[] a = m.computeIfAbsent(ip, k -> new double[2]);
        a[0] += r[0];
        a[1] += r[1];
    }

    /**
     * IP del servidor si la regla es la 200 del core que lo entrega (destino /32 protegido y
     * reescritura de la MAC de destino: solo la tiene el core al que está conectado el servidor).
     */
    private static String victimaDe(FlowEntry e, Parametros p) {
        if (e.tableId() != 0 || e.priority() != P_ENTREGA_CORE) {
            return null;
        }
        Criterion c = e.selector().getCriterion(Criterion.Type.IPV4_DST);
        if (!(c instanceof IPCriterion)) {
            return null;
        }
        IpPrefix pre = ((IPCriterion) c).ip();
        if (pre.prefixLength() != 32) {
            return null;
        }
        String ip = pre.address().toString();
        if (!p.protegida(ip)) {
            return null;
        }
        for (Instruction i : e.treatment().immediate()) {
            if (i.type() == Instruction.Type.L2MODIFICATION
                    && ((L2ModificationInstruction) i).subtype() == L2ModificationInstruction.L2SubType.ETH_DST) {
                return ip;
            }
        }
        return null;
    }

    private boolean esBinding(FlowEntry e) {
        ApplicationId m1 = appM1;
        return m1 != null && e.appId() == m1.id() && e.tableId() == Pipeline.T_ADMISION
                && e.priority() == Pipeline.P_BINDING && Cookies.tipo(e.id().value()) == Cookies.SESION;
    }

    /** Permiso 110, 100 o 60: solo «ir a la Tabla 2», sin otras acciones ni meter. */
    private static boolean esPermiso(FlowEntry e) {
        int pr = e.priority();
        if (pr != Pipeline.P_CURSO && pr != Pipeline.P_PERMISO && pr != Pipeline.P_DNS) {
            return false;
        }
        TrafficTreatment t = e.treatment();
        Instructions.TableTypeTransition tt = t.tableTransition();
        if (tt == null || tt.tableId() == null || tt.tableId() != Pipeline.T_ENTREGA || !t.meters().isEmpty()) {
            return false;
        }
        for (Instruction i : t.immediate()) {
            if (i.type() != Instruction.Type.NOACTION) {
                return false;
            }
        }
        return true;
    }

    private static String ipDe(TrafficSelector s, Criterion.Type tipo) {
        Criterion c = s.getCriterion(tipo);
        return c instanceof IPCriterion ? ((IPCriterion) c).ip().address().toString() : null;
    }

    /** Coincidencia de un selector; cualquier campo que no sea IPv4, protocolo o puerto destino impide clonarlo. */
    static Coincidencia coincidencia(TrafficSelector s) {
        String src = null;
        String dst = null;
        Integer proto = null;
        Integer puerto = null;
        boolean ok = true;
        for (Criterion c : s.criteria()) {
            switch (c.type()) {
                case ETH_TYPE:
                    break;
                case IPV4_SRC:
                    src = ((IPCriterion) c).ip().toString();
                    break;
                case IPV4_DST:
                    dst = ((IPCriterion) c).ip().toString();
                    break;
                case IP_PROTO:
                    proto = (int) ((IPProtocolCriterion) c).protocol();
                    break;
                case TCP_DST:
                    puerto = ((TcpPortCriterion) c).tcpPort().toInt();
                    break;
                case UDP_DST:
                    puerto = ((UdpPortCriterion) c).udpPort().toInt();
                    break;
                default:
                    ok = false;
            }
        }
        return new Coincidencia(src, dst, proto, puerto, ok);
    }

    // ------------------------------------------------------------------ víctimas (master del core)

    private void olvidarVictimas(Set<String> vistas) {
        for (Iterator<Map.Entry<String, VictimaLocal>> it = victimas.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, VictimaLocal> e = it.next();
            if (!vistas.contains(e.getKey())) {
                // La regla 200 ya no está o el core cambió de master: la nueva master la retoma.
                // Solo se borra la alarma si es la que publicó esta instancia.
                Victima v = e.getValue().v;
                String val = Versioned.valueOrNull(alarmas.get(e.getKey()));
                if (v.fase() != Victima.Fase.NORMAL && val != null && val.startsWith(v.inicioMs() + ";")) {
                    alarmas.remove(e.getKey());
                }
                it.remove();
            }
        }
    }

    private void evaluarVictimas(Map<String, double[]> muestras, long ahora) {
        Parametros p = cfg;
        for (Map.Entry<String, double[]> m : muestras.entrySet()) {
            VictimaLocal vl = victimas.get(m.getKey());
            if (vl == null) {
                continue;
            }
            Victima v = vl.v;
            String ip = v.ip();
            if (vl.nueva) {
                vl.nueva = false;
                String previa = Versioned.valueOrNull(alarmas.get(ip));
                if (previa != null && v.fase() == Victima.Fase.NORMAL) {
                    long inicio;
                    try {
                        inicio = Long.parseLong(previa.split(";")[0]);
                    } catch (NumberFormatException ex) {
                        inicio = ahora;
                    }
                    v.adoptarAlarma(inicio);
                    evento("AlarmaAdoptada", ip + ": la publicó la instancia anterior; sigue hasta " + p.muestrasCalma
                            + " muestras de calma");
                }
            }
            Victima.Cambio c = v.muestra(m.getValue()[0], m.getValue()[1], ahora, p);
            switch (c) {
                case ALARMA:
                    alarmas.put(ip, valorAlarma(v));
                    avisados.removeIf(k -> k.endsWith(">" + ip));
                    evento("DdosDetectado", String.format("victima %s en %s: %.0f pps / %.1f Mb/s (θ %.0f pps / %.1f Mb/s,"
                                    + " μ %.0f pps); primera muestra sobre θ %s; t_det >= %d ms tras esa muestra",
                            ip, vl.core, v.ultimaPps(), v.ultimaMbps(), v.umbralPps(), v.umbralMbps(),
                            v.lineaPps().media(), hora(v.primeraSobreMs()), ahora - v.primeraSobreMs()));
                    break;
                case ESCALAR:
                    alarmas.put(ip, valorAlarma(v));
                    if (modoActivo()) {
                        escalar(vl, ahora);
                    } else {
                        evento("DdosEscalado", String.format("victima %s sigue sobre θ (%.0f pps): en OBSERVACION no se"
                                + " instala la 350", ip, v.ultimaPps()));
                    }
                    break;
                case FIN:
                    desescalar(vl, "fin del ataque");
                    alarmas.remove(ip);
                    evento("DdosFinalizado", String.format("victima %s: %d muestras bajo θ (%.0f pps); duró %d s, pico"
                                    + " %.0f pps / %.1f Mb/s", ip, p.muestrasCalma, v.ultimaPps(),
                            (ahora - v.inicioMs()) / 1000, v.picoPps(), v.picoMbps()));
                    break;
                default:
                    if (v.fase() != Victima.Fase.NORMAL) {
                        alarmas.put(ip, valorAlarma(v));   // tasas al día para las masters del acceso
                    }
            }
        }
    }

    private static String valorAlarma(Victima v) {
        return v.inicioMs() + ";" + Math.round(v.ultimaPps()) + ";" + String.format("%.1f", v.ultimaMbps()) + ";"
                + v.fase() + ";" + Math.round(v.umbralPps()) + ";" + String.format("%.1f", v.umbralMbps());
    }

    /** 350 en el core: copia de cada 200 hacia la víctima, con un meter agregado de L_v pps. */
    private void escalar(VictimaLocal vl, long ahora) {
        if (!vl.limite.isEmpty() || vl.base.isEmpty()) {
            return;
        }
        String ip = vl.v.ip();
        if (!reservar(vl.core, vl.base.size())) {
            evento("ReservaLlena", "no se instala la 350 de " + ip + " en " + vl.core);
            return;
        }
        Parametros p = cfg;
        MeterId m = tomarMeter(vl.core, p.limiteVictimaPps);
        int i = 0;
        List<FlowRule> rs = new ArrayList<>();
        for (FlowEntry b : vl.base.values()) {
            FlowRule r = DefaultFlowRule.builder().forDevice(vl.core).forTable(b.tableId()).withPriority(P_LIMITE_CORE)
                    .withSelector(b.selector()).withTreatment(conMeter(b.treatment(), m))
                    .withCookie(Cookies.cookie(appId, Cookies.MITIGACION, Coincidencia.aEntero(ip), i++))
                    .makePermanent().build();
            rs.add(r);
            vl.limite.put(r.id().value(), r);
        }
        vl.meter = m;
        vl.escaladaMs = ahora;
        long alarma = vl.v.inicioMs();
        aplicar(rs, "escalar " + ip, () -> evento("LimiteVictimaInstalado", String.format(
                "350 hacia %s en %s (meter %s, %d pps): %d ms desde la alarma", ip, vl.core, m, p.limiteVictimaPps,
                ahora() - alarma)));
        evento("DdosEscalado", String.format("victima %s sigue sobre θ (%.0f pps / %.1f Mb/s) con los orígenes ya"
                + " limitados: ataque distribuido; límite agregado de %d pps en el core", ip, vl.v.ultimaPps(),
                vl.v.ultimaMbps(), p.limiteVictimaPps));
    }

    private void desescalar(VictimaLocal vl, String motivo) {
        if (vl.limite.isEmpty()) {
            return;
        }
        flowRuleService.removeFlowRules(vl.limite.values().toArray(new FlowRule[0]));
        evento("LimiteVictimaRetirado", "350 hacia " + vl.v.ip() + " en " + vl.core + " (" + motivo + ")");
        vl.limite.clear();
        vl.meter = null;          // lo retira recolectarMeters
    }

    /** Tratamiento de la 200 con el meter delante (las salidas, el espejo al IDS y la MAC se conservan). */
    private static TrafficTreatment conMeter(TrafficTreatment t, MeterId m) {
        TrafficTreatment.Builder b = DefaultTrafficTreatment.builder().meter(m);
        for (Instruction i : t.immediate()) {
            if (i.type() != Instruction.Type.NOACTION && i.type() != Instruction.Type.METER) {
                b.add(i);
            }
        }
        if (t.tableTransition() != null) {
            b.add(t.tableTransition());
        }
        return b.build();
    }

    /** 350 propia presente en el switch: suma su contador a la víctima y la adopta si no la conocía. */
    private String adoptar350(DeviceId d, FlowEntry e, Map<String, double[]> muestras, long ahora) {
        String ip = ipDe(e.selector(), Criterion.Type.IPV4_DST);
        if (ip == null) {
            return null;
        }
        VictimaLocal vl = victimas.computeIfAbsent(ip, VictimaLocal::new);
        vl.core = d;
        if (!vl.limite.containsKey(e.id().value())) {
            vl.limite.put(e.id().value(), e);
            for (Instructions.MeterInstruction mi : e.treatment().meters()) {
                vl.meter = mi.meterId();
            }
            if (vl.v.fase() != Victima.Fase.ESCALADA) {
                vl.v.adoptarEscalada(ahora);
                alarmas.putIfAbsent(ip, valorAlarma(vl.v));
                evento("LimiteVictimaAdoptado", "350 hacia " + ip + " en " + d + " ya instalada (reinicio o cambio de master)");
            }
        }
        sumar(muestras, ip, vl.contador(e.id().value()).leer(e.packets(), e.bytes(), e.lastSeen()));
        return ip;
    }

    // ------------------------------------------------------------------ orígenes (master del acceso)

    /** Por cada víctima en alarma, limita a las sesiones locales que envían sobre r_o y tienen permiso hacia ella. */
    private void mitigarOrigenes() {
        Parametros p = cfg;
        boolean activo = modoActivo();
        long ahora = ahora();
        Map<String, Long> vigentes = new HashMap<>();
        for (Map.Entry<String, Versioned<String>> a : alarmas.entrySet()) {
            String val = Versioned.valueOrNull(a.getValue());
            if (val != null) {
                try {
                    vigentes.put(a.getKey(), Long.parseLong(val.split(";")[0]));
                } catch (NumberFormatException ex) {
                    vigentes.put(a.getKey(), ahora);
                }
            }
        }
        for (Map.Entry<String, Long> a : vigentes.entrySet()) {
            String v = a.getKey();
            for (SesionLocal s : sesiones.values()) {
                if (s.tasa == null || ahora - s.tasaMs > 3L * p.periodoSeg * 1000 || !p.origenAlto(s.tasa[0], s.tasa[1])
                        || s.ip.equals(v) || !mastershipService.isLocalMaster(s.sw)) {
                    continue;
                }
                String k = s.ip + ">" + v;
                List<Coincidencia> clones = clonesPara(s.sw, s.ip, v);
                Par existente = pares.get(k);
                if (existente != null) {
                    if (activo) {
                        ampliar(existente, clones);    // permisos nuevos hacia la víctima (p. ej., otro puerto)
                    }
                    continue;
                }
                if (clones.isEmpty()) {
                    if (avisados.add(k)) {
                        evento("OrigenSinPermiso", String.format("%s (%.0f pps) no tiene permiso hacia %s: su tráfico"
                                + " no llega al servidor (lo descarta R2)", s.ip, s.tasa[0], v));
                    }
                    continue;
                }
                if (!activo) {
                    if (avisados.add(k)) {
                        evento("LimiteOrigen", String.format("(OBSERVACION, no se instala) %s %s -> %s: %.0f pps / %.1f"
                                + " Mb/s", s.ip, usuario(s.ip), v, s.tasa[0], s.tasa[1]));
                    }
                    continue;
                }
                limitar(s, v, a.getValue(), clones, ahora);
            }
        }
    }

    /** Copias reducidas de los permisos del switch que llevan al origen hacia la víctima (sin repetir). */
    private List<Coincidencia> clonesPara(DeviceId sw, String origen, String victima) {
        Set<Coincidencia> r = new LinkedHashSet<>();
        for (Permiso pm : permisos.getOrDefault(sw, Collections.<Permiso>emptyList())) {
            if (pm.c.permite(origen, victima)) {
                r.add(pm.c.reducida(origen, victima));
            }
        }
        return new ArrayList<>(r);
    }

    private void limitar(SesionLocal s, String v, long alarmaMs, List<Coincidencia> clones, long ahora) {
        Parametros p = cfg;
        String k = s.ip + ">" + v;
        if (!reservar(s.sw, clones.size())) {
            if (avisados.add(k)) {
                evento("ReservaLlena", "no se limita " + k + " en " + s.sw);
            }
            return;
        }
        MeterId m = tomarMeter(s.sw, p.limiteOrigenPps);
        Par par = new Par(s.ip, v, s.sw);
        par.meter = m;
        par.alarmaMs = alarmaMs;
        par.pedidoMs = ahora;
        par.usuario = usuario(s.ip);
        List<Integer> libres = indicesLibres(s.sw, s.ip, clones.size());
        List<FlowRule> rs = new ArrayList<>();
        for (int i = 0; i < clones.size(); i++) {
            FlowRule r = regla120(s.sw, s.ip, libres.get(i), clones.get(i), m, p.idleSeg);
            rs.add(r);
            par.reglas.put(r.id().value(), r);
        }
        pares.put(k, par);
        evento("LimiteOrigen", String.format("%s %s -> %s: %.0f pps / %.1f Mb/s (r_o %.0f pps / %.0f Mb/s); %d reglas 120"
                        + " %s, meter %s de %d pps, idle %d s", s.ip, par.usuario, v, s.tasa[0], s.tasa[1], p.origenPps,
                p.origenMbps, rs.size(), clones, m, p.limiteOrigenPps, p.idleSeg));
        aplicar(rs, "limitar " + k, () -> {
            long t = ahora();
            par.instaladoMs = t;
            evento("LimiteOrigenInstalado", String.format("%s -> %s en %s: t_mit = %d ms desde la alarma", s.ip, v, s.sw,
                    t - alarmaMs));
        });
    }

    /** Agrega a un par las copias de permisos que aún no tiene, con el mismo meter. */
    private void ampliar(Par par, List<Coincidencia> clones) {
        Set<Coincidencia> tiene = new HashSet<>();
        for (FlowRule r : par.reglas.values()) {
            tiene.add(coincidencia(r.selector()));
        }
        List<Coincidencia> faltan = new ArrayList<>();
        for (Coincidencia c : clones) {
            if (!tiene.contains(c)) {
                faltan.add(c);
            }
        }
        if (faltan.isEmpty() || par.meter == null || !reservar(par.sw, faltan.size())) {
            return;
        }
        List<Integer> libres = indicesLibres(par.sw, par.origen, faltan.size());
        List<FlowRule> rs = new ArrayList<>();
        for (int i = 0; i < faltan.size(); i++) {
            FlowRule r = regla120(par.sw, par.origen, libres.get(i), faltan.get(i), par.meter, cfg.idleSeg);
            rs.add(r);
            par.reglas.put(r.id().value(), r);
        }
        par.pedidoMs = ahora();
        aplicar(rs, "ampliar " + par.clave(), () -> { });
        evento("LimiteOrigenAmpliado", par.clave() + ": " + faltan);
    }

    private List<Integer> indicesLibres(DeviceId sw, String origen, int n) {
        Set<Integer> usados = new HashSet<>();
        for (Par x : pares.values()) {
            if (x.sw.equals(sw) && x.origen.equals(origen)) {
                for (long c : x.reglas.keySet()) {
                    usados.add(Cookies.indice(c));
                }
            }
        }
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < 256 && l.size() < n; i++) {
            if (!usados.contains(i)) {
                l.add(i);
            }
        }
        while (l.size() < n) {
            l.add(255);
        }
        return l;
    }

    private FlowRule regla120(DeviceId sw, String origen, int indice, Coincidencia c, MeterId m, int idle) {
        TrafficSelector.Builder s = DefaultTrafficSelector.builder().matchEthType(Ethernet.TYPE_IPV4)
                .matchIPSrc(Ip4Prefix.valueOf(c.ipOrigen)).matchIPDst(Ip4Prefix.valueOf(c.ipDestino));
        if (c.proto != null) {
            s.matchIPProtocol(c.proto.byteValue());
            if (c.puerto != null && c.proto == 6) {
                s.matchTcpDst(TpPort.tpPort(c.puerto));
            } else if (c.puerto != null && c.proto == 17) {
                s.matchUdpDst(TpPort.tpPort(c.puerto));
            }
        }
        TrafficTreatment t = DefaultTrafficTreatment.builder().meter(m).transition(Pipeline.T_ENTREGA).build();
        return DefaultFlowRule.builder().forDevice(sw).forTable(Pipeline.T_AUTORIZACION).withPriority(Pipeline.P_LIMITE_R4)
                .withSelector(s.build()).withTreatment(t)
                .withCookie(Cookies.cookie(appId, Cookies.MITIGACION, Coincidencia.aEntero(origen), indice))
                .makeTemporary(idle).build();
    }

    /** 120 propia presente en el switch: suma su contador al par y lo reconstruye si no lo conocía. */
    private String adoptar120(DeviceId d, FlowEntry e, long ahora) {
        String src = ipDe(e.selector(), Criterion.Type.IPV4_SRC);
        String dst = ipDe(e.selector(), Criterion.Type.IPV4_DST);
        if (src == null || dst == null) {
            return null;
        }
        String k = src + ">" + dst;
        Par par = pares.get(k);
        if (par == null) {
            par = new Par(src, dst, d);
            par.instaladoMs = ahora;
            par.usuario = usuario(src);
            pares.put(k, par);
            evento("LimiteOrigenAdoptado", k + " en " + d + " ya instalada (reinicio o cambio de master)");
        }
        if (!par.reglas.containsKey(e.id().value())) {
            par.reglas.put(e.id().value(), e);
        }
        if (par.meter == null) {
            for (Instructions.MeterInstruction mi : e.treatment().meters()) {
                par.meter = mi.meterId();
            }
        }
        double[] r = par.contadores.computeIfAbsent(e.id().value(), c -> new Contador())
                .leer(e.packets(), e.bytes(), e.lastSeen());
        if (r != null) {
            if (par.muestra == null) {
                par.muestra = new double[2];
            }
            par.muestra[0] += r[0];
            par.muestra[1] += r[1];
        }
        return k;
    }

    /** Pares cuyas 120 ya no están: el switch las retiró por idle_timeout (el origen dejó de enviar). */
    private void olvidarParesSinReglas(Set<String> vistos, long ahora) {
        for (Iterator<Par> it = pares.values().iterator(); it.hasNext(); ) {
            Par par = it.next();
            if (!vistos.contains(par.clave()) && ahora - par.pedidoMs > GRACIA_MS
                    && mastershipService.isLocalMaster(par.sw)) {
                it.remove();
                evento("LimiteOrigenRetirado", par.clave() + " en " + par.sw + ": el switch la retiró (el origen dejó de"
                        + " enviar " + cfg.idleSeg + " s) o la retiró TI");
            }
        }
    }

    /** Liberación gradual de los pares: calma del origen, permiso retirado o sesión cerrada. */
    private void mantenerPares(Set<DeviceId> leidos, long ahora) {
        Parametros p = cfg;
        List<Par> lista = new ArrayList<>(pares.values());
        for (Par par : lista) {
            if (!leidos.contains(par.sw)) {
                continue;
            }
            double[] m = par.muestra;
            par.muestra = null;
            if (ahora - par.pedidoMs <= GRACIA_MS) {
                continue;
            }
            if (!sesiones.containsKey(par.origen)) {
                retirarPar(par, "la sesión del origen ya no está activa");
                continue;
            }
            boolean cubierto = true;
            for (FlowRule r : par.reglas.values()) {
                Coincidencia c = coincidencia(r.selector());
                boolean alguno = false;
                for (Permiso pm : permisos.getOrDefault(par.sw, Collections.<Permiso>emptyList())) {
                    if (pm.c.cubre(c)) {
                        alguno = true;
                        break;
                    }
                }
                cubierto &= alguno;
            }
            if (!cubierto) {
                retirarPar(par, "el permiso que copiaba ya no está (cambió la política o la sesión)");
                continue;
            }
            if (m != null && par.estado.muestra(m[0], m[1], p)) {
                if (par.estado.vioAlto()) {
                    retirarPar(par, String.format("origen en calma: %d muestras bajo r_o (%.0f pps hacia la víctima)",
                            p.muestrasCalma, m[0]));
                } else {
                    retirarPar(par, "descartado: el origen no envió a esta víctima sobre r_o (falso positivo de atribución)");
                    evento("FalsoPositivoOrigen", par.clave() + " (" + par.estado.muestras() + " muestras, máx. bajo r_o)");
                }
            }
        }
    }

    private void retirarPar(Par par, String motivo) {
        pares.remove(par.clave());
        if (!par.reglas.isEmpty()) {
            flowRuleService.removeFlowRules(par.reglas.values().toArray(new FlowRule[0]));
        }
        evento("LimiteOrigenRetirado", par.clave() + " en " + par.sw + " (" + motivo + ")");
    }

    private void sesionCerrada(String ip) {
        for (Par par : new ArrayList<>(pares.values())) {
            if (par.origen.equals(ip) && mastershipService.isLocalMaster(par.sw)) {
                retirarPar(par, "SessionClosed de M1");
            }
        }
        sesiones.remove(ip);
    }

    /** RULE_REMOVED de una regla propia: si nadie la pidió (idle_timeout), se actualiza el estado. */
    private void reglaRetirada(FlowRule r) {
        long c = r.id().value();
        for (Par par : new ArrayList<>(pares.values())) {
            if (par.reglas.remove(c) != null && par.reglas.isEmpty()) {
                pares.remove(par.clave());
                evento("LimiteOrigenRetirado", par.clave() + " en " + par.sw + ": el switch la retiró (idle_timeout de "
                        + cfg.idleSeg + " s: el origen dejó de enviar a la víctima)");
            }
        }
        for (VictimaLocal vl : victimas.values()) {
            vl.limite.remove(c);
        }
    }

    // ------------------------------------------------------------------ reserva y meters

    private boolean reservar(DeviceId d, int n) {
        MitigationReserveService r = reservaServicio;
        if (r != null) {
            return r.reservar(d, n, Requisito.R4);
        }
        return propiasPorSwitch.getOrDefault(d, 0) + n <= cfg.reservaLocal;
    }

    /** Ajusta la parte de R4 en la reserva al número real de reglas propias del switch. */
    private void conciliarReserva(DeviceId d, int real) {
        MitigationReserveService r = reservaServicio;
        if (r == null) {
            return;
        }
        try {
            Integer u = r.usadas(d).get(Requisito.R4);
            int usadas = u == null ? 0 : u;
            if (real > usadas && !r.reservar(d, real - usadas, Requisito.R4)) {
                log.warn("M4b: {} tiene {} reglas de R4 y la reserva solo admite {}", d, real, usadas + r.libres(d));
            } else if (real < usadas) {
                r.liberar(d, usadas - real, Requisito.R4);
            }
        } catch (Exception ex) {
            log.debug("M4b: reserva no disponible ({})", ex.toString());
        }
    }

    private static String clavePool(DeviceId d, int pps) {
        return d + "|" + pps;
    }

    private Band banda(int pps) {
        return DefaultBand.builder().ofType(Band.Type.DROP).withRate(pps).burstSize(Math.max(1, pps / 5)).build();
    }

    private MeterRequest.Builder solicitud(DeviceId d, int pps) {
        return DefaultMeterRequest.builder().forDevice(d).fromApp(appId).withUnit(Meter.Unit.PKTS_PER_SEC).burst()
                .withBands(Collections.singletonList(banda(pps)));
    }

    private MeterId pedirMeter(DeviceId d, int pps) {
        MeterId id = meterService.submit(solicitud(d, pps).add()).id();
        pedidos.put(d + "|" + id, ahora());
        return id;
    }

    private boolean meterListo(DeviceId d, MeterId id, long ahora) {
        for (Meter m : meterService.getMeters(d)) {
            if (m.id().equals(id)) {
                return m.state() == MeterState.ADDED || ahora - pedidos.getOrDefault(d + "|" + id, 0L) >= ESPERA_METER_MS;
            }
        }
        return false;
    }

    /** Un meter del pool ya confirmado; si no hay, se crea y se espera hasta 1 s (como M2 y M5). */
    private MeterId tomarMeter(DeviceId d, int pps) {
        long ahora = ahora();
        Deque<MeterId> q = pool.get(clavePool(d, pps));
        if (q != null) {
            for (Iterator<MeterId> it = q.iterator(); it.hasNext(); ) {
                MeterId m = it.next();
                if (meterListo(d, m, ahora)) {
                    it.remove();
                    return m;
                }
            }
        }
        MeterId m = pedirMeter(d, pps);
        for (int i = 0; i < 10 && !meterListo(d, m, ahora()); i++) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return m;
    }

    private void reponerPool(Set<DeviceId> leidos, long ahora) {
        Parametros p = cfg;
        for (DeviceId d : leidos) {
            boolean acceso = !permisos.getOrDefault(d, Collections.<Permiso>emptyList()).isEmpty();
            boolean core = false;
            for (VictimaLocal vl : victimas.values()) {
                core |= d.equals(vl.core);
            }
            if (acceso) {
                reponer(d, p.limiteOrigenPps, POOL_ACCESO);
            }
            if (core) {
                reponer(d, p.limiteVictimaPps, POOL_CORE);
            }
        }
    }

    private void reponer(DeviceId d, int pps, int objetivo) {
        Deque<MeterId> q = pool.computeIfAbsent(clavePool(d, pps), k -> new ArrayDeque<>());
        while (q.size() < objetivo) {
            q.add(pedirMeter(d, pps));
        }
    }

    /**
     * Meters propios de los switches de esta instancia que ya no usa ninguna regla ni el pool: se
     * retiran. Los que sobreviven a un reinicio con la tasa vigente vuelven al pool.
     */
    private void recolectarMeters(Set<DeviceId> leidos, long ahora) {
        Parametros p = cfg;
        Set<String> usados = new HashSet<>();
        for (Par par : pares.values()) {
            if (par.meter != null) {
                usados.add(par.sw + "|" + par.meter);
            }
        }
        for (VictimaLocal vl : victimas.values()) {
            if (vl.meter != null) {
                usados.add(vl.core + "|" + vl.meter);
            }
        }
        for (Map.Entry<String, Deque<MeterId>> e : pool.entrySet()) {
            String d = e.getKey().substring(0, e.getKey().indexOf('|'));
            for (MeterId m : e.getValue()) {
                usados.add(d + "|" + m);
            }
        }
        for (DeviceId d : leidos) {
            Set<MeterId> presentes = new HashSet<>();
            for (Meter m : meterService.getMeters(d)) {
                if (!appId.equals(m.appId()) || m.state() == MeterState.PENDING_REMOVE) {
                    continue;
                }
                presentes.add(m.id());
                String k = d + "|" + m.id();
                if (usados.contains(k) || ahora - pedidos.getOrDefault(k, 0L) < 10_000) {
                    continue;
                }
                long tasa = m.bands().isEmpty() ? -1 : m.bands().iterator().next().rate();
                Deque<MeterId> q = pool.get(clavePool(d, (int) tasa));
                boolean origen = tasa == p.limiteOrigenPps
                        && !permisos.getOrDefault(d, Collections.<Permiso>emptyList()).isEmpty();
                if (modoActivo() && q != null && q.size() < (origen ? POOL_ACCESO : POOL_CORE)
                        && m.unit() == Meter.Unit.PKTS_PER_SEC) {
                    q.add(m.id());                   // sobrevivió a un reinicio: vuelve al pool
                    continue;
                }
                meterService.withdraw(solicitud(d, (int) Math.max(1, tasa)).remove(), (MeterCellId) m.id());
                pedidos.remove(k);
            }
            // Del pool salen los meters que ya no existen en el switch
            for (Map.Entry<String, Deque<MeterId>> e : pool.entrySet()) {
                if (e.getKey().startsWith(d + "|")) {
                    e.getValue().removeIf(m -> !presentes.contains(m)
                            && ahora - pedidos.getOrDefault(d + "|" + m, 0L) >= 10_000);
                }
            }
        }
    }

    private void retirarTodoLocal() {
        flowRuleService.removeFlowRulesById(appId);
        MitigationReserveService r = reservaServicio;
        for (Device dev : deviceService.getAvailableDevices()) {
            DeviceId d = dev.id();
            if (!mastershipService.isLocalMaster(d)) {
                continue;
            }
            for (Meter m : meterService.getMeters(d)) {
                if (appId.equals(m.appId())) {
                    long tasa = m.bands().isEmpty() ? 1 : m.bands().iterator().next().rate();
                    meterService.withdraw(solicitud(d, (int) Math.max(1, tasa)).remove(), (MeterCellId) m.id());
                }
            }
            if (r != null) {
                Integer u = r.usadas(d).get(Requisito.R4);
                if (u != null && u > 0) {
                    r.liberar(d, u, Requisito.R4);
                }
            }
        }
        for (String v : victimas.keySet()) {
            alarmas.remove(v);
        }
        log.info("M4b: reglas, meters y reserva de R4 retirados en los switches de {}", nodo);
    }

    // ------------------------------------------------------------------ TI: modo y liberación

    private void procesarLiberaciones(long ahora) {
        for (Map.Entry<String, Versioned<String>> e : estado.entrySet()) {
            String k = e.getKey();
            if (!k.startsWith(LIBERAR)) {
                continue;
            }
            long ts;
            try {
                ts = Long.parseLong(Versioned.valueOrNull(e.getValue()));
            } catch (Exception ex) {
                continue;
            }
            if (ahora - ts > 600_000) {
                estado.remove(k);
                liberadas.remove(k);
                continue;
            }
            Long visto = liberadas.get(k);
            if (visto != null && visto == ts) {
                continue;
            }
            liberadas.put(k, ts);
            String ip = k.substring(LIBERAR.length());
            boolean todo = "todo".equals(ip);
            for (VictimaLocal vl : victimas.values()) {
                if (todo || vl.v.ip().equals(ip)) {
                    vl.v.reiniciar();
                    vl.limite.clear();
                    vl.meter = null;
                }
            }
            for (Par par : new ArrayList<>(pares.values())) {
                if (todo || par.origen.equals(ip) || par.victima.equals(ip)) {
                    pares.remove(par.clave());
                }
            }
            avisados.clear();
        }
    }

    @Override
    public Parametros parametros() {
        return cfg;
    }

    @Override
    public String modo() {
        String m = estado == null ? null : Versioned.valueOrNull(estado.get("modo"));
        return m != null ? m : cfg.modo;
    }

    private boolean modoActivo() {
        return "ACTIVO".equalsIgnoreCase(modo());
    }

    @Override
    public void modo(String m) {
        String x = m.trim().toUpperCase();
        if (!x.equals("ACTIVO") && !x.equals("OBSERVACION")) {
            throw new IllegalArgumentException("modo: ACTIVO u OBSERVACION");
        }
        estado.put("modo", x);
        evento("Modo", x + " (los límites ya instalados siguen hasta que venzan o se liberen)");
    }

    @Override
    public int liberar(String ip) {
        String x = ip.trim();
        boolean todo = "todo".equalsIgnoreCase(x);
        if (!todo) {
            Ip4Address.valueOf(x);           // valida la IP
        }
        List<FlowRule> quitar = new ArrayList<>();
        for (FlowEntry e : flowRuleService.getFlowEntriesById(appId)) {
            if (todo || x.equals(ipDe(e.selector(), Criterion.Type.IPV4_SRC))
                    || x.equals(ipDe(e.selector(), Criterion.Type.IPV4_DST))) {
                quitar.add(e);
            }
        }
        if (!quitar.isEmpty()) {
            flowRuleService.removeFlowRules(quitar.toArray(new FlowRule[0]));
        }
        if (todo) {
            alarmas.clear();
        } else {
            alarmas.remove(x);
        }
        estado.put(LIBERAR + (todo ? "todo" : x), String.valueOf(ahora()));
        evento("LiberacionManual", (todo ? "todas las IP" : x) + ": " + quitar.size() + " reglas retiradas");
        return quitar.size();
    }

    // ------------------------------------------------------------------ consola

    @Override
    public List<String> resumen(int eventos) {
        List<String> l = enHilo(() -> resumenEnHilo(), null);
        if (l == null) {
            l = new ArrayList<>();
            l.add("M4b: el hilo no respondió en 5 s (¿ciclo largo?). Último ciclo: " + ultimoCicloMs + " ms");
        }
        int n = 0;
        l.add("Bitácora de " + nodo + " (más reciente primero):");
        for (String b : bitacora) {
            if (n++ >= eventos) {
                break;
            }
            l.add("  " + b);
        }
        return l;
    }

    private List<String> resumenEnHilo() {
        Parametros p = cfg;
        List<String> l = new ArrayList<>();
        l.add(String.format("M4b en %s · modo %s · último ciclo %d ms (%s) · reserva %s", nodo, modo(), ultimoCicloMs,
                ultimoCicloInicio > 0 ? hora(ultimoCicloInicio) : "-",
                reservaServicio != null ? "compartida con R3 (M5)" : "local (" + p.reservaLocal + " por switch)"));
        l.add("Parámetros: " + p);
        l.add("Víctimas vigiladas en esta instancia (master del core):");
        if (victimas.isEmpty()) {
            l.add("  (ninguna: esta instancia no es master del core de los servidores)");
        } else {
            l.add(String.format("  %-14s %-20s %-9s %8s %8s %7s %7s %8s %7s %4s", "IP", "core", "fase", "pps", "θ pps",
                    "Mb/s", "θ Mb/s", "μ pps", "σ pps", "n"));
            for (VictimaLocal vl : victimas.values()) {
                Victima v = vl.v;
                l.add(String.format("  %-14s %-20s %-9s %8.0f %8.0f %7.1f %7.1f %8.0f %7.0f %4d", v.ip(), vl.core,
                        v.fase(), v.ultimaPps(), v.umbralPps(), v.ultimaMbps(), v.umbralMbps(), v.lineaPps().media(),
                        v.lineaPps().desviacion(), v.lineaPps().muestras()));
            }
        }
        l.add("Alarmas del clúster:");
        if (alarmas.isEmpty()) {
            l.add("  (ninguna)");
        }
        for (Map.Entry<String, Versioned<String>> a : alarmas.entrySet()) {
            String[] x = String.valueOf(Versioned.valueOrNull(a.getValue())).split(";");
            String desde;
            try {
                desde = hora(Long.parseLong(x[0]));
            } catch (NumberFormatException ex) {
                desde = "?";
            }
            l.add(String.format("  %-14s %s desde %s · %s pps · %s Mb/s", a.getKey(), x.length > 3 ? x[3] : "?", desde,
                    x.length > 1 ? x[1] : "?", x.length > 2 ? x[2] : "?"));
        }
        l.add("Reglas de R4 en el clúster:");
        int n = 0;
        for (FlowEntry e : flowRuleService.getFlowEntriesById(appId)) {
            n++;
            String meter = e.treatment().meters().isEmpty() ? "-" : e.treatment().meters().iterator().next().meterId()
                    .toString();
            String src = ipDe(e.selector(), Criterion.Type.IPV4_SRC);
            l.add(String.format("  %-20s %3d  %s -> %s  meter %s  %d paq  %d s  %s", e.deviceId(), e.priority(),
                    src == null ? "*" : src, ipDe(e.selector(), Criterion.Type.IPV4_DST), meter, e.packets(),
                    e.life(), e.state()));
        }
        if (n == 0) {
            l.add("  (ninguna)");
        }
        MitigationReserveService r = reservaServicio;
        if (r != null && !propiasPorSwitch.isEmpty()) {
            l.add("Reserva de mitigación (switches de esta instancia):");
            for (DeviceId d : propiasPorSwitch.keySet()) {
                Map<Requisito, Integer> u = r.usadas(d);
                l.add(String.format("  %-20s M %d · R3 %d · R4 %d · libres %d", d, r.capacidad(d),
                        u.getOrDefault(Requisito.R3, 0), u.getOrDefault(Requisito.R4, 0), r.libres(d)));
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ utilidades

    private String usuario(String ip) {
        SessionService s = sessionService;
        if (s == null) {
            return "?";
        }
        try {
            SesionInfo x = s.getSessionByIp(Ip4Address.valueOf(ip));
            return x == null ? "?" : x.usuario() + " (sesión " + x.id() + ")";
        } catch (Exception e) {
            return "?";
        }
    }

    private void aplicar(List<FlowRule> rs, String que, Runnable listo) {
        FlowRuleOperations.Builder ops = FlowRuleOperations.builder();
        for (FlowRule r : rs) {
            ops.add(r);
        }
        flowRuleService.apply(ops.build(new FlowRuleOperationsContext() {
            @Override
            public void onSuccess(FlowRuleOperations o) {
                enCola(listo);
            }

            @Override
            public void onError(FlowRuleOperations o) {
                log.warn("M4b: el switch rechazó reglas al {}: {}", que, o);
            }
        }));
    }

    private void evento(String nombre, String detalle) {
        log.info("M4b: {} {}", nombre, detalle);
        bitacora.addFirst(hora(ahora()) + " " + nombre + " " + detalle);
        while (bitacora.size() > BITACORA) {
            bitacora.pollLast();
        }
    }

    /** Reloj de M4b (un banco de pruebas puede sustituirlo). */
    long ahora() {
        return System.currentTimeMillis();
    }

    private static String hora(long ms) {
        return HORA.format(Instant.ofEpochMilli(ms));
    }

    private void enCola(Runnable r) {
        try {
            hilo.execute(() -> {
                try {
                    r.run();
                } catch (Exception e) {
                    log.warn("M4b: error en una tarea", e);
                }
            });
        } catch (Exception e) {
            log.debug("M4b: hilo detenido ({})", e.toString());
        }
    }

    private <T> T enHilo(Callable<T> c, T siFalla) {
        try {
            return hilo.submit(c).get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("M4b: tarea sin respuesta: {}", e.toString());
            return siFalla;
        }
    }
}
