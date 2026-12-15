package sifac.comun.entidades;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

public class TipoCambio {
    private final BigDecimal colonesPorDolar;
    private final LocalDate fechaIndicador;
    private final Instant fechaConsulta;
    private final boolean almacenado;

    public TipoCambio(BigDecimal colonesPorDolar, LocalDate fechaIndicador, Instant fechaConsulta) {
        this(colonesPorDolar, fechaIndicador, fechaConsulta, false);
    }

    private TipoCambio(BigDecimal colonesPorDolar, LocalDate fechaIndicador, Instant fechaConsulta,
            boolean almacenado) {
        if (colonesPorDolar == null || colonesPorDolar.signum() <= 0
                || colonesPorDolar.precision() > 24 || colonesPorDolar.scale() > 12) {
            throw new IllegalArgumentException("Tipo de cambio inválido");
        }
        this.colonesPorDolar = colonesPorDolar;
        this.fechaIndicador = Objects.requireNonNull(fechaIndicador);
        this.fechaConsulta = Objects.requireNonNull(fechaConsulta);
        this.almacenado = almacenado;
    }

    public BigDecimal getColonesPorDolar() {
        return colonesPorDolar;
    }

    public LocalDate getFechaIndicador() {
        return fechaIndicador;
    }

    public Instant getFechaConsulta() {
        return fechaConsulta;
    }

    public boolean esAlmacenado() {
        return almacenado;
    }

    public TipoCambio comoAlmacenado() {
        return new TipoCambio(colonesPorDolar, fechaIndicador, fechaConsulta, true);
    }
}
