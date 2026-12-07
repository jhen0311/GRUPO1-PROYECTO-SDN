"""Caso 4.2.2 del plan del LAB7: adaptador Suricata -> M4a (ids_adapter).
- Normalizar: alertas completas, campos opcionales y alertas incompletas (hallazgo H1).
- Seguir eve.json: rotación con copytruncate (hallazgo H-U5), rotación con create y línea cortada.
- Procesar: una alerta incompleta se descarta sin enviar nada y sin detener el adaptador.
Uso (desde r3-ataques-encubiertos/ids): python3 -m unittest -v tests.test_ids_adapter
"""
import os, shutil, sys, tempfile, threading, time, unittest
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import ids_adapter as a  # noqa: E402

COMPLETA = {"event_type": "alert", "src_ip": "10.16.17.10", "dest_ip": "10.200.1.10", "dest_port": 443,
            "proto": "TCP", "in_iface": "ens5",
            "alert": {"signature_id": 1000002, "category": "Attempted User Privilege Gain",
                      "signature": "TEL354 fuerza bruta HTTP", "severity": 2}}


class Normalizar(unittest.TestCase):
    def test_alerta_completa(self):
        p = a.normalizar(COMPLETA)
        self.assertEqual((p["src_ip"], p["dst_ip"], p["dst_port"], p["proto"], p["sid"], p["severidad"]),
                         ("10.16.17.10", "10.200.1.10", 443, "tcp", 1000002, 2))

    def test_campos_opcionales_por_defecto(self):
        ev = {k: v for k, v in COMPLETA.items() if k not in ("dest_port", "proto")}
        ev["alert"] = {"signature_id": 1000004}
        p = a.normalizar(ev)
        self.assertEqual((p["dst_port"], p["proto"], p["severidad"], p["categoria"]), (0, "tcp", 3, ""))

    def test_alerta_incompleta_se_descarta_sin_excepcion(self):
        """H1: sin dest_ip ni signature_id, normalizar devuelve None en vez de lanzar KeyError."""
        ev = {"event_type": "alert", "src_ip": "10.16.17.10", "alert": {"signature": "x"}}
        try:
            p = a.normalizar(ev)
        except KeyError as e:
            self.fail("normalizar lanzó KeyError %s con una alerta incompleta" % e)
        self.assertIsNone(p)

    def test_cada_campo_obligatorio(self):
        """H1: basta con que falte uno de los obligatorios (alert, signature_id, src_ip, dest_ip)."""
        for quitar in ("alert", "src_ip", "dest_ip"):
            ev = {k: v for k, v in COMPLETA.items() if k != quitar}
            self.assertIsNone(a.normalizar(ev), quitar)
        ev = dict(COMPLETA, alert={"signature": "sin sid"})
        self.assertIsNone(a.normalizar(ev), "signature_id")

    def test_entradas_que_no_son_alertas(self):
        self.assertIsNone(a.normalizar([]))
        self.assertIsNone(a.normalizar(dict(COMPLETA, alert="texto")))


class Procesar(unittest.TestCase):
    def setUp(self):
        self.enviadas = []
        self._enviar = a.enviar
        a.enviar = lambda p: self.enviadas.append(p) or True
        self.estado = {"vistos": {}, "cuenta": 0, "t0": time.time(), "descartadas": 0}

    def tearDown(self):
        a.enviar = self._enviar

    def test_incompleta_no_se_envia_y_la_siguiente_si(self):
        """H1: tras una alerta incompleta, la siguiente alerta válida se sigue enviando."""
        import json
        a.procesar('{"event_type": "alert", "src_ip": "10.16.17.10", "alert": {}}\n', self.estado)
        a.procesar(json.dumps(COMPLETA) + "\n", self.estado)
        self.assertEqual(self.estado["descartadas"], 1)
        self.assertEqual([p["sid"] for p in self.enviadas], [1000002])

    def test_lineas_que_no_son_alertas_se_ignoran(self):
        for linea in ("no es json\n", "[1, 2]\n", '{"event_type": "flow"}\n'):
            a.procesar(linea, self.estado)
        self.assertEqual((self.enviadas, self.estado["descartadas"]), ([], 0))


def siguiente(gen, plazo=3.0):
    """next(gen) con plazo: el generador de seguir() bloquea mientras no haya líneas nuevas."""
    res = {}
    h = threading.Thread(target=lambda: res.setdefault("v", next(gen)), daemon=True)
    h.start()
    h.join(plazo)
    return res.get("v")


class SeguirEve(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.ruta = os.path.join(self.dir, "eve.json")
        with open(self.ruta, "w") as f:
            f.write('{"viejo": "%s"}\n' % ("x" * 2000))   # contenido anterior al arranque: no se lee
        self.gen = a.seguir(self.ruta, espera=0.05)

    def tearDown(self):
        self.gen.close()                                   # cierra eve.json (finally de seguir)
        shutil.rmtree(self.dir, ignore_errors=True)

    def escribir(self, texto, modo="a"):
        with open(self.ruta, modo) as f:
            f.write(texto)

    def test_arranca_al_final_del_archivo(self):
        r = {}
        t = threading.Thread(target=lambda: r.setdefault("v", next(self.gen)), daemon=True)
        t.start()
        time.sleep(0.2)
        self.escribir('{"n": 1}\n')
        t.join(3)
        self.assertEqual(r.get("v"), '{"n": 1}\n')

    def test_copytruncate_vuelve_al_inicio(self):
        """H-U5: logrotate con copytruncate vacía el mismo archivo (mismo inodo). La alerta
        siguiente debe leerse igual, sin reiniciar el adaptador."""
        r = {}
        t = threading.Thread(target=lambda: r.setdefault("v", next(self.gen)), daemon=True)
        t.start(); time.sleep(0.2)
        self.escribir('{"antes": "%s"}\n' % ("y" * 500))
        t.join(3)
        self.assertTrue(r.get("v", "").startswith('{"antes"'))
        ino = os.stat(self.ruta).st_ino
        os.truncate(self.ruta, 0)                          # lo que hace copytruncate
        self.escribir('{"despues": 1}\n')
        self.assertEqual(os.stat(self.ruta).st_ino, ino)   # mismo inodo, como en el IDS del slice
        self.assertEqual(siguiente(self.gen), '{"despues": 1}\n')

    def test_rotacion_con_create_reabre(self):
        r = {}
        t = threading.Thread(target=lambda: r.setdefault("v", next(self.gen)), daemon=True)
        t.start(); time.sleep(0.2)
        self.escribir('{"a": 1}\n')
        t.join(3)
        os.rename(self.ruta, self.ruta + ".1")             # lo que hace la rotación con create
        self.escribir('{"nuevo": 1}\n', "w")
        self.assertEqual(siguiente(self.gen), '{"nuevo": 1}\n')

    def test_linea_cortada_se_completa(self):
        """Una línea que Suricata aún escribe no se entrega a medias (antes se perdía como JSON inválido)."""
        r = {}
        t = threading.Thread(target=lambda: r.setdefault("v", next(self.gen)), daemon=True)
        t.start(); time.sleep(0.2)
        self.escribir('{"event_type": ')
        time.sleep(0.3)
        self.assertNotIn("v", r)                           # todavía no hay línea completa
        self.escribir('"alert"}\n')
        t.join(3)
        self.assertEqual(r.get("v"), '{"event_type": "alert"}\n')


if __name__ == "__main__":
    unittest.main()
