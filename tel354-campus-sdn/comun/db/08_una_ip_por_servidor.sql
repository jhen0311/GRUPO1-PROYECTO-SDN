-- =====================================================================
-- 08_una_ip_por_servidor.sql · v10 (C1, observación O3 de la presustentación del LAB7)
--
-- Una IP por servidor: el recurso se distingue por el puerto, no por la IP.
--   S-RECURSOS 10.200.1.10  Campus Virtual 443 · SSH 22 (sshd) · Biblioteca 8443 ·
--                           BD académica 5432 · BD administrativa 5433
--   S-CURSOS   10.200.2.10  Lab SDN 8181 · SSH 22 (sshd) · Nube TEL141 443 · Curso 3 8000
--
-- Solo para migrar una base ya cargada: 03_seed_demo.sql ya trae estos valores. Idempotente
-- (actualiza por nombre). Los ids no cambian, así que permiso_rol y las cookies de M2
-- (0x18f03…RRRR = recurso, rol) siguen valiendo.
--
-- El trigger recurso_cambio avisa a M2 (policy_changed), que recalcula la matriz y reemplaza
-- en caliente las reglas 100 afectadas de la Tabla 1 de cada switch de acceso, sin reiniciar nada.
-- Las reglas 110 (cursos) son de cada sesión: conviene migrar sin sesiones abiertas.
--
-- Uso (S-IDENTIDAD): su - postgres -c "psql -d campus -v ON_ERROR_STOP=1" < comun/db/08_una_ip_por_servidor.sql
-- =====================================================================
BEGIN;
UPDATE recurso SET ip = '10.200.1.10', puerto = 8443 WHERE nombre = 'Biblioteca (HTTPS)';
UPDATE recurso SET ip = '10.200.1.10', puerto = 5432 WHERE nombre = 'BD académica';
UPDATE recurso SET ip = '10.200.1.10', puerto = 5433 WHERE nombre = 'BD administrativa';
UPDATE recurso SET ip = '10.200.2.10', puerto = 443  WHERE nombre = 'Nube TEL141 (Horizon)';
UPDATE recurso SET ip = '10.200.2.10', puerto = 8000 WHERE nombre = 'Curso 3 (web)';
UPDATE curso SET nombre = 'Curso 3 del piloto (S-CURSOS, 10.200.2.10:8000)' WHERE codigo = 'CUR03';
COMMIT;

SELECT id, nombre, host(ip) AS ip, protocolo, puerto, curso_id FROM recurso ORDER BY ip, puerto;
