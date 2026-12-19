package pe.edu.pucp.tel354.m4b.cli;

import org.apache.karaf.shell.api.action.Argument;
import org.apache.karaf.shell.api.action.Command;
import org.apache.karaf.shell.api.action.lifecycle.Service;
import org.onosproject.cli.AbstractShellCommand;
import pe.edu.pucp.tel354.m4b.M4bServicio;

/**
 * tel354:r4-liberar ‹IP|todo› — TI retira los límites de R4 de una IP (víctima u origen) o de todas,
 * y reinicia su detección. Si el ataque sigue, M4b lo vuelve a detectar.
 */
@Service
@Command(scope = "tel354", name = "r4-liberar", description = "Retira los límites de R4 de una IP o de todas")
public class R4LiberarComando extends AbstractShellCommand {

    @Argument(index = 0, name = "ip", description = "IP de la víctima o del origen, o «todo»", required = true)
    private String ip;

    @Override
    protected void doExecute() {
        int n = get(M4bServicio.class).liberar(ip);
        print("R4: %d reglas retiradas (%s). La detección de esa IP vuelve a empezar.", n, ip);
    }
}
