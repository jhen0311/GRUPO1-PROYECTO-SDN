package pe.edu.pucp.tel354.m4b.cli;

import org.apache.karaf.shell.api.action.Command;
import org.apache.karaf.shell.api.action.Option;
import org.apache.karaf.shell.api.action.lifecycle.Service;
import org.onosproject.cli.AbstractShellCommand;
import pe.edu.pucp.tel354.m4b.M4bServicio;

/**
 * tel354:r4 [-e N] — estado de M4b en esta instancia: víctimas que vigila (si es master del core),
 * alarmas y reglas de R4 de todo el clúster, reserva y bitácora. Con onos-cli todos se ve cada instancia.
 */
@Service
@Command(scope = "tel354", name = "r4", description = "Estado de M4b (R4): víctimas, alarmas, límites y bitácora")
public class R4Comando extends AbstractShellCommand {

    @Option(name = "-e", aliases = "--eventos", description = "Líneas de la bitácora (por defecto 15)")
    private int eventos = 15;

    @Override
    protected void doExecute() {
        for (String l : get(M4bServicio.class).resumen(eventos)) {
            print("%s", l);
        }
    }
}
