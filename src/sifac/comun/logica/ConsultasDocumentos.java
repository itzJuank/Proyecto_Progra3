package sifac.comun.logica;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import sifac.comun.entidades.Documento;

final class ConsultasDocumentos {
    private ConsultasDocumentos() {
    }

    static List<Documento> listarDelDia(List<Documento> origen, LocalDate fecha) {
        List<Documento> documentos = new ArrayList<>();
        for (Documento documento : origen) {
            if (fecha.equals(documento.getFechaEmision())) {
                documentos.add(documento);
            }
        }
        documentos.sort(Comparator.comparing(Documento::calcularTotalColones)
                .thenComparingLong(Documento::getNumero));
        return documentos;
    }

    static Documento buscarPorNumero(List<Documento> origen, long numero) {
        List<Documento> documentos = new ArrayList<>(origen);
        documentos.sort(Comparator.comparingLong(Documento::getNumero));
        List<Long> numeros = new ArrayList<>();
        for (Documento documento : documentos) {
            numeros.add(documento.getNumero());
        }
        int indice = Collections.binarySearch(numeros, numero);
        return indice < 0 ? null : documentos.get(indice);
    }

    static BigDecimal calcularCierre(List<Documento> confirmadosDelDia) {
        BigDecimal total = BigDecimal.ZERO;
        for (Documento documento : confirmadosDelDia) {
            total = total.add(documento.calcularTotalColones());
        }
        return total;
    }
}
