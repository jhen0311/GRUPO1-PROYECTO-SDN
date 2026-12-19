package pe.edu.pucp.tel354.m4b.cli;

import org.apache.karaf.shell.api.action.Argument;
import org.apache.karaf.shell.api.action.Command;
import org.apache.karaf.shell.api.action.lifecycle.Service;
import org.onosproject.cli.AbstractShellCommand;
import pe.edu.pucp.tel354.m4b.M4bServicio;

/** tel354:r4-modo [ACTIVO|OBSERVACION] — muestra o cambia el modo de M4b (en todo el clúster). */
@Service
@Command(scope = "tel354", name = "r4-modo", description = "Muestra o cambia el modo de M4b (R4)")
public class R4ModoComando extends AbstractShellCommand {

    @Argument(index = 0, name = "modo", description = "ACTIVO u OBSERVACION", required = false)
    private String modo;

    @Override
    protected void doExecute() {
        M4bServicio m4b = get(M4bServicio.class);
        if (modo != null) {
            m4b.modo(modo);
        }
        print("Modo de M4b: %s", m4b.modo());
    }
}
