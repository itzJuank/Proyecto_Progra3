package sifac.comun.entidades;

import java.math.BigDecimal;

public class NotaCredito extends Documento {
    public NotaCredito(Cliente cliente, BigDecimal porcentajeImpuesto) {
        super(cliente, porcentajeImpuesto);
    }

    @Override
    public TipoDocumento getTipoDocumento() {
        return TipoDocumento.NOTA_CREDITO;
    }

    @Override
    public BigDecimal calcularTotal() {
        return calcularTotalConImpuesto();
    }

    @Override
    public boolean descuentaInventario() {
        return false;
    }

    @Override
    protected int signoMontos() {
        return -1;
    }
}
