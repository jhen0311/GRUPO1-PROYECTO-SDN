"""Caso 4.2.2 del plan del LAB7: normalización de alertas de Suricata (ids_adapter.normalizar).
Uso (desde r3-ataques-encubiertos/ids): python3 -m unittest -v tests.test_ids_adapter
"""
import os, sys, unittest
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import ids_adapter as a  # noqa: E402

COMPLETA = {"event_type": "alert", "src_ip": "10.17.0.10", "dest_ip": "10.200.1.10", "dest_port": 80,
            "proto": "TCP", "in_iface": "ens5",
            "alert": {"signature_id": 1000002, "category": "Attempted User Privilege Gain",
                      "signature": "TEL354 fuerza bruta HTTP", "severity": 2}}


class Normalizar(unittest.TestCase):
    def test_alerta_completa(self):
        p = a.normalizar(COMPLETA)
        self.assertEqual((p["src_ip"], p["dst_ip"], p["dst_port"], p["proto"], p["sid"], p["severidad"]),
                         ("10.17.0.10", "10.200.1.10", 80, "tcp", 1000002, 2))

    def test_campos_opcionales_por_defecto(self):
        ev = {k: v for k, v in COMPLETA.items() if k not in ("dest_port", "proto")}
        ev["alert"] = {"signature_id": 1000004}
        p = a.normalizar(ev)
        self.assertEqual((p["dst_port"], p["proto"], p["severidad"], p["categoria"]), (0, "tcp", 3, ""))

    def test_alerta_incompleta_se_descarta_sin_excepcion(self):
        """Esperado: None (descartar) sin interrumpir el adaptador. Hoy lanza KeyError (hallazgo H1)."""
        ev = {"event_type": "alert", "src_ip": "10.17.0.10", "alert": {"signature": "x"}}
        try:
            p = a.normalizar(ev)
        except KeyError as e:
            self.fail("normalizar lanzó KeyError %s con una alerta incompleta" % e)
        self.assertIsNone(p)


if __name__ == "__main__":
    unittest.main()
