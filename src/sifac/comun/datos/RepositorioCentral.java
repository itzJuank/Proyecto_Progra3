package sifac.comun.datos;

import java.io.IOException;
import java.util.List;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Existencia;
import sifac.comun.entidades.SolicitudDocumento;

public interface RepositorioCentral {
    ConfirmacionDocumento enviar(SolicitudDocumento solicitud) throws IOException;

    List<Existencia> consultarInventario() throws IOException;
}
