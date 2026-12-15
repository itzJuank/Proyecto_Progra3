package sifac.comun.entidades;

import java.time.LocalDate;

public class ConfirmacionDocumento {
    private final long numero;
    private final LocalDate fecha;
    private final String motivoRechazo;

    private ConfirmacionDocumento(long numero, LocalDate fecha, String motivoRechazo) {
        this.numero = numero;
        this.fecha = fecha;
        this.motivoRechazo = motivoRechazo;
    }

    public static ConfirmacionDocumento aceptada(long numero, LocalDate fecha) {
        if (numero <= 0 || fecha == null) {
            throw new IllegalArgumentException("Consecutivo o fecha inválidos");
        }
        return new ConfirmacionDocumento(numero, fecha, null);
    }

    public static ConfirmacionDocumento rechazada(String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("Indique el motivo de rechazo");
        }
        return new ConfirmacionDocumento(0, null, motivo);
    }

    public boolean fueAceptada() {
        return numero > 0;
    }

    public long getNumero() {
        return numero;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public String getMotivoRechazo() {
        return motivoRechazo;
    }
}
