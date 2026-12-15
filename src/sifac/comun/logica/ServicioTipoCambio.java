package sifac.comun.logica;

import java.io.IOException;
import java.util.function.Consumer;
import sifac.comun.datos.CacheTipoCambio;
import sifac.comun.datos.RepositorioTipoCambio;
import sifac.comun.entidades.TipoCambio;

public class ServicioTipoCambio {
    private final RepositorioTipoCambio bccr;
    private final CacheTipoCambio cache;
    private final Consumer<String> avisar;
    private TipoCambio ultimo;

    public ServicioTipoCambio(RepositorioTipoCambio bccr, CacheTipoCambio cache, Consumer<String> avisar) {
        this.bccr = bccr;
        this.cache = cache;
        this.avisar = avisar;
        try {
            ultimo = cache.leer();
        } catch (IOException excepcion) {
            avisar.accept("No se pudo leer el tipo de cambio almacenado.");
        }
    }

    public synchronized TipoCambio consultar() throws IOException {
        TipoCambio actual;
        try {
            actual = bccr.consultar();
            if (actual == null || (ultimo != null
                    && actual.getFechaIndicador().isBefore(ultimo.getFechaIndicador()))) {
                throw new IOException("El BCCR no devolvió una cotización actualizada");
            }
        } catch (IOException excepcion) {
            if (ultimo != null) {
                return ultimo.comoAlmacenado();
            }
            throw new IOException("BCCR no disponible y sin tipo de cambio almacenado. "
                    + "Puedes continuar facturando en colones.", excepcion);
        }
        ultimo = actual;
        try {
            cache.guardar(actual);
        } catch (IOException excepcion) {
            avisar.accept("El tipo de cambio consultado quedó solo en memoria.");
        }
        return actual;
    }
}
