package sifac.comun.entidades;

import java.math.BigDecimal;

public class FacturaCredito extends Documento {
    public FacturaCredito(Cliente cliente, BigDecimal porcentajeImpuesto) {
        super(cliente, porcentajeImpuesto);
    }

    @Override
    public TipoDocumento getTipoDocumento() {
        return TipoDocumento.CREDITO;
    }

    @Override
    public BigDecimal calcularTotal() {
        return calcularTotalConImpuesto();
    }

    @Override
    public boolean descuentaInventario() {
        return true;
    }
}
