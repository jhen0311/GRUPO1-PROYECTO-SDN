-- =====================================================================
-- 07_bloqueo.sql · R1-03: bloqueo temporal de la cuenta por intentos fallidos
--
-- El bloqueo es un atributo de la cuenta (R1), no de la sesión ni del tráfico: lo aplica
-- FreeRADIUS, que ve todos los intentos aunque lleguen por switches atendidos por instancias
-- de ONOS distintas, y el estado vive en PostgreSQL (compartido). M1 no cambia.
--
--   N = 5 fallos dentro de una ventana de 600 s  ->  cuenta bloqueada 900 s
--   Un login correcto reinicia el contador. Una cuenta bloqueada recibe el mismo
--   Access-Reject que una contraseña errada o un usuario inexistente (R1-02).
--
-- FreeRADIUS (sites/campus-inner) llama a:
--   campus_cuenta_bloqueada(uid)  en authorize, antes del bind LDAP (no se prueba la clave)
--   campus_registrar_fallo(uid)   en Post-Auth-Type REJECT
--   campus_login_exitoso(uid)     en post-auth, tras resolver el rol efectivo
-- TI desbloquea con campus_desbloquear(uid).
-- Auditoría: el bloqueo y el desbloqueo manual quedan en auth_log (CUENTA_BLOQUEADA, CUENTA_DESBLOQUEADA).
--
-- Idempotente. Uso: su postgres -c "psql -d campus -v ON_ERROR_STOP=1" < comun/db/07_bloqueo.sql
-- =====================================================================
BEGIN;

ALTER TABLE usuario ADD COLUMN IF NOT EXISTS intentos_fallidos SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE usuario ADD COLUMN IF NOT EXISTS primer_fallo      TIMESTAMPTZ;   -- inicio de la ventana
ALTER TABLE usuario ADD COLUMN IF NOT EXISTS bloqueado_hasta   TIMESTAMPTZ;   -- NULL o pasado: habilitada

-- is_locked: la cuenta está bloqueada ahora. Usuario inexistente: false (no revela nada).
CREATE OR REPLACE FUNCTION campus_cuenta_bloqueada(p_uid TEXT) RETURNS BOOLEAN
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
    SELECT COALESCE((SELECT bloqueado_hasta > now() FROM usuario WHERE uid_ldap = p_uid), false);
$$;

-- register_failed_attempt: suma un fallo en la ventana; al llegar a p_max, bloquea p_bloqueo s.
-- Devuelve 'SIN_CUENTA', 'FALLO <n>' o 'BLOQUEADA'. Un intento sobre una cuenta ya bloqueada
-- no suma ni extiende el bloqueo.
CREATE OR REPLACE FUNCTION campus_registrar_fallo(p_uid TEXT, p_max INT DEFAULT 5,
                                                  p_ventana INT DEFAULT 600, p_bloqueo INT DEFAULT 900)
RETURNS TEXT LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = public AS $$
DECLARE
    u usuario%ROWTYPE;
    n INT;
    t0 TIMESTAMPTZ;
BEGIN
    SELECT * INTO u FROM usuario WHERE uid_ldap = p_uid FOR UPDATE;
    IF NOT FOUND THEN
        RETURN 'SIN_CUENTA';
    END IF;
    IF u.bloqueado_hasta IS NOT NULL AND u.bloqueado_hasta > now() THEN
        RETURN 'BLOQUEADA';
    END IF;
    IF u.primer_fallo IS NULL OR now() - u.primer_fallo > make_interval(secs => p_ventana) THEN
        n := 1; t0 := now();                                 -- ventana nueva
    ELSE
        n := u.intentos_fallidos + 1; t0 := u.primer_fallo;
    END IF;
    IF n >= p_max THEN
        UPDATE usuario SET intentos_fallidos = 0, primer_fallo = NULL,
                           bloqueado_hasta = now() + make_interval(secs => p_bloqueo)
         WHERE id = u.id;
        -- Auditoría: M6 registra cada Access-Reject sin usuario (M1 solo ve 'anonymous');
        -- el bloqueo sí queda con la cuenta.
        INSERT INTO auth_log (evento, usuario_id, detalle)
        VALUES ('CUENTA_BLOQUEADA', u.id, jsonb_build_object('usuario', p_uid, 'intentos', n,
                'ventana_s', p_ventana, 'bloqueo_s', p_bloqueo,
                'bloqueado_hasta', now() + make_interval(secs => p_bloqueo)));
        RETURN 'BLOQUEADA';
    END IF;
    UPDATE usuario SET intentos_fallidos = n, primer_fallo = t0 WHERE id = u.id;
    RETURN 'FALLO ' || n;
END $$;

-- Login correcto: reinicia el contador (no toca un bloqueo vigente: no se llega aquí bloqueado).
CREATE OR REPLACE FUNCTION campus_login_exitoso(p_uid TEXT) RETURNS INT
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = public AS $$
DECLARE n INT;
BEGIN
    UPDATE usuario SET intentos_fallidos = 0, primer_fallo = NULL
     WHERE uid_ldap = p_uid AND (intentos_fallidos > 0 OR primer_fallo IS NOT NULL);
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END $$;

-- Desbloqueo manual por TI (y para repetir las pruebas).
CREATE OR REPLACE FUNCTION campus_desbloquear(p_uid TEXT) RETURNS INT
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = public AS $$
DECLARE n INT; u usuario%ROWTYPE;
BEGIN
    SELECT * INTO u FROM usuario WHERE uid_ldap = p_uid FOR UPDATE;
    IF u.bloqueado_hasta > now() THEN                    -- solo si había un bloqueo vigente
        INSERT INTO auth_log (evento, usuario_id, detalle)
        VALUES ('CUENTA_DESBLOQUEADA', u.id, jsonb_build_object('usuario', p_uid, 'motivo', 'MANUAL_TI'));
    END IF;
    UPDATE usuario SET intentos_fallidos = 0, primer_fallo = NULL, bloqueado_hasta = NULL
     WHERE uid_ldap = p_uid;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END $$;

-- Rol efectivo: una cuenta bloqueada también devuelve REJECT (segunda barrera, por si
-- la consulta se llama sin pasar por authorize). Mismo cuerpo que 01_schema.sql más esa condición.
CREATE OR REPLACE FUNCTION campus_rol_efectivo(p_uid TEXT) RETURNS TEXT
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = public AS $$
DECLARE
    u        usuario%ROWTYPE;
    restante INTEGER;
    r        rol%ROWTYPE;
BEGIN
    SELECT * INTO u FROM usuario WHERE uid_ldap = p_uid;
    IF NOT FOUND OR u.estado <> 'ACTIVO' OR u.bloqueado_hasta > now() THEN
        RETURN 'REJECT';                                   -- paso 1: inexistente, no activa o bloqueada
    END IF;

    SELECT LEAST(EXTRACT(EPOCH FROM (q.fin - now())), 43200)::int INTO restante
    FROM cuarentena q
    WHERE q.usuario_id = u.id AND now() BETWEEN q.inicio AND q.fin
    ORDER BY q.fin DESC LIMIT 1;
    IF FOUND THEN                                          -- paso 1: sanción vigente
        SELECT * INTO r FROM rol WHERE nombre = 'CUARENTENA';
        RETURN r.nombre || '|' || r.octeto || '|' || GREATEST(restante, 60) || '|' || r.max_sesiones;
    END IF;

    SELECT x.* INTO r                                      -- pasos 2 y 3: rol base o inscripción de la misma rama
    FROM rol b
    JOIN rol x ON x.id = b.id
               OR (x.rama = b.rama AND x.nombre IN (
                     SELECT i.tipo FROM inscripcion i
                     JOIN ciclo c ON c.id = i.ciclo_id
                     WHERE i.usuario_id = u.id
                       AND current_date BETWEEN c.inicio AND c.fin))
    WHERE b.id = u.rol_base_id
    ORDER BY x.rango DESC
    LIMIT 1;

    RETURN r.nombre || '|' || r.octeto || '|' || r.session_timeout || '|' || r.max_sesiones;  -- paso 4
END $$;

REVOKE ALL ON FUNCTION campus_cuenta_bloqueada(TEXT), campus_registrar_fallo(TEXT, INT, INT, INT),
                       campus_login_exitoso(TEXT), campus_desbloquear(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION campus_cuenta_bloqueada(TEXT), campus_registrar_fallo(TEXT, INT, INT, INT),
                          campus_login_exitoso(TEXT) TO radius_ro;
-- campus_desbloquear queda solo para postgres (TI).

COMMIT;
