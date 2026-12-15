package sifac.pruebas;

import sifac.comun.datos.RepositorioTipoCambioBccr;
import sifac.comun.entidades.TipoCambio;

public class VerificarBccr {
    public static void main(String[] argumentos) throws Exception {
        TipoCambio tasa = RepositorioTipoCambioBccr.desdeEntorno().consultar();
        System.out.println("Consulta de red | BCCR | indicador 318, referencia de venta");
        System.out.println("Fecha del indicador | " + tasa.getFechaIndicador());
        System.out.println("CRC por USD | " + tasa.getColonesPorDolar().toPlainString());
        System.out.println("Consulta exitosa, hora UTC | " + tasa.getFechaConsulta());
    }
}
