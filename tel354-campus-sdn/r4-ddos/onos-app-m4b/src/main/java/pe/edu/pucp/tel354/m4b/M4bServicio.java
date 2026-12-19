package pe.edu.pucp.tel354.m4b;

import pe.edu.pucp.tel354.m4b.nucleo.Parametros;

import java.util.List;

/** Lo que M4b ofrece a sus comandos de consola (tel354:r4, tel354:r4-modo, tel354:r4-liberar). */
public interface M4bServicio {

    Parametros parametros();

    /** Modo del clúster: ACTIVO u OBSERVACION. */
    String modo();

    void modo(String modo);

    /** Estado legible: víctimas de esta instancia, alarmas y límites del clúster, bitácora local. */
    List<String> resumen(int eventos);

    /**
     * Retira los límites de R4 de una IP (víctima u origen) o de todas ("todo") y reinicia su
     * detección. Si el ataque sigue, se vuelve a detectar.
     *
     * @return reglas retiradas
     */
    int liberar(String ip);
}
