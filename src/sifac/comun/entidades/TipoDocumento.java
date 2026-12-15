package sifac.comun.entidades;

import java.math.BigDecimal;
import java.util.function.BiFunction;

public enum TipoDocumento {
    CONTADO("Factura de contado", FacturaContado::new),
    CREDITO("Factura de crédito", FacturaCredito::new),
    NOTA_CREDITO("Nota de crédito", NotaCredito::new),
    PROFORMA("Proforma", Proforma::new);

    private final String nombre;
    private final BiFunction<Cliente, BigDecimal, Documento> constructor;

    TipoDocumento(String nombre, BiFunction<Cliente, BigDecimal, Documento> constructor) {
        this.nombre = nombre;
        this.constructor = constructor;
    }

    public Documento crear(Cliente cliente, BigDecimal impuesto) {
        return constructor.apply(cliente, impuesto);
    }

    @Override
    public String toString() {
        return nombre;
    }
}
