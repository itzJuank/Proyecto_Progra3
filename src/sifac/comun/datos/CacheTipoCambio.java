package sifac.comun.datos;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import sifac.comun.entidades.TipoCambio;

public class CacheTipoCambio {
    private final Path archivo;

    public CacheTipoCambio(Path archivo) {
        this.archivo = archivo;
    }

    public TipoCambio leer() throws IOException {
        List<String> lineas = ArchivoPrivado.leer(archivo);
        if (lineas.isEmpty()) {
            return null;
        }
        String[] campos = lineas.get(0).split("\\|", -1);
        if (lineas.size() != 1 || campos.length != 3) {
            throw new IOException("La caché del tipo de cambio tiene un formato inválido");
        }
        try {
            return new TipoCambio(new BigDecimal(campos[0]), LocalDate.parse(campos[1]),
                    Instant.parse(campos[2]));
        } catch (RuntimeException excepcion) {
            throw new IOException("El tipo de cambio almacenado es inválido", excepcion);
        }
    }

    public void guardar(TipoCambio tipoCambio) throws IOException {
        ArchivoPrivado.guardar(archivo, List.of(tipoCambio.getColonesPorDolar().toPlainString()
                + "|" + tipoCambio.getFechaIndicador() + "|" + tipoCambio.getFechaConsulta()));
    }
}
