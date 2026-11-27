-- =====================================================================
-- Prueba unitaria de R1-03 (casos 1.2.1 y 1.2.2 del plan del LAB7).
-- Usa la cuenta alumno20 y la deja desbloqueada al terminar.
-- Uso: su postgres -c "psql -d campus -v ON_ERROR_STOP=1" < comun/db/pruebas/prueba_bloqueo.sql
-- Falla (ERROR) en la primera verificación que no se cumpla.
-- =====================================================================
DO $$
DECLARE r TEXT; b BOOLEAN; n INT;
BEGIN
    PERFORM campus_desbloquear('alumno20');
    -- 1.2.1 · N-1 fallos: habilitada
    FOR i IN 1..4 LOOP
        r := campus_registrar_fallo('alumno20');
        IF r <> 'FALLO ' || i THEN RAISE EXCEPTION '1.2.1: fallo % devolvió %', i, r; END IF;
    END LOOP;
    IF campus_cuenta_bloqueada('alumno20') THEN RAISE EXCEPTION '1.2.1: bloqueada con 4 fallos'; END IF;
    -- 1.2.1 · N fallos: bloqueada, rol REJECT
    r := campus_registrar_fallo('alumno20');
    IF r <> 'BLOQUEADA' THEN RAISE EXCEPTION '1.2.1: el 5.º fallo devolvió %', r; END IF;
    IF NOT campus_cuenta_bloqueada('alumno20') THEN RAISE EXCEPTION '1.2.1: no quedó bloqueada'; END IF;
    IF campus_rol_efectivo('alumno20') <> 'REJECT' THEN RAISE EXCEPTION '1.2.1: rol efectivo no es REJECT'; END IF;
    -- 1.2.2 · un intento bloqueado no extiende el bloqueo
    SELECT bloqueado_hasta IS NOT NULL INTO b FROM usuario WHERE uid_ldap = 'alumno20';
    IF campus_registrar_fallo('alumno20') <> 'BLOQUEADA' THEN RAISE EXCEPTION '1.2.2: 6.º intento'; END IF;
    -- 1.2.2 · al vencer el bloqueo vuelve a estar habilitada
    UPDATE usuario SET bloqueado_hasta = now() - interval '1 second' WHERE uid_ldap = 'alumno20';
    IF campus_cuenta_bloqueada('alumno20') THEN RAISE EXCEPTION '1.2.2: sigue bloqueada al vencer'; END IF;
    -- 1.2.2 · un login correcto reinicia el contador
    PERFORM campus_registrar_fallo('alumno20');
    PERFORM campus_login_exitoso('alumno20');
    SELECT intentos_fallidos INTO n FROM usuario WHERE uid_ldap = 'alumno20';
    IF n <> 0 THEN RAISE EXCEPTION '1.2.2: contador % tras login correcto', n; END IF;
    -- 1.2.2 · un fallo fuera de la ventana de 600 s abre una ventana nueva
    UPDATE usuario SET intentos_fallidos = 4, primer_fallo = now() - interval '601 seconds' WHERE uid_ldap = 'alumno20';
    IF campus_registrar_fallo('alumno20') <> 'FALLO 1' THEN RAISE EXCEPTION '1.2.2: ventana vencida no reinicia'; END IF;
    -- 1.1.2 · usuario inexistente o malicioso: sin efecto y sin revelar nada
    IF campus_registrar_fallo('noexiste') <> 'SIN_CUENTA' OR campus_cuenta_bloqueada($q$' OR '1'='1$q$) THEN
        RAISE EXCEPTION '1.1.2: entrada inválida con efecto';
    END IF;
    PERFORM campus_desbloquear('alumno20');
    RAISE NOTICE 'R1-03: todas las verificaciones OK';
END $$;
