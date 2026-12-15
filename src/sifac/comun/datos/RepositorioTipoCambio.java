package sifac.comun.datos;

import java.io.IOException;
import sifac.comun.entidades.TipoCambio;

public interface RepositorioTipoCambio {
    TipoCambio consultar() throws IOException;
}
