package sifac.comun.entidades;

import java.util.Objects;
import java.util.UUID;

public class SolicitudDocumento {
    private final UUID identificador;
    private final Documento documento;

    public SolicitudDocumento(UUID identificador, Documento documento) {
        this.identificador = Objects.requireNonNull(identificador);
        this.documento = Objects.requireNonNull(documento);
    }

    public UUID getIdentificador() {
        return identificador;
    }

    public Documento getDocumento() {
        return documento;
    }
}
