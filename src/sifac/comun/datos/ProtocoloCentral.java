package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.Existencia;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Moneda;
import sifac.comun.entidades.Producto;
import sifac.comun.entidades.SolicitudDocumento;
import sifac.comun.entidades.TipoDocumento;

public final class ProtocoloCentral {
    public static final String CONSULTAR_INVENTARIO = "INVENTARIO";
    private static final int MAXIMO_MENSAJE = 65_536;

    private ProtocoloCentral() {
    }

    public static void escribirLinea(BufferedWriter salida, String mensaje) throws IOException {
        if (mensaje.length() > MAXIMO_MENSAJE) {
            throw new IOException("El mensaje excede el tamaño permitido");
        }
        salida.write(mensaje);
        salida.newLine();
        salida.flush();
    }

    public static String leerLinea(BufferedReader entrada) throws IOException {
        StringBuilder mensaje = new StringBuilder();
        long limite = System.nanoTime() + 10_000_000_000L;
        int caracter;
        while ((caracter = entrada.read()) != -1) {
            if (caracter == '\n') {
                return mensaje.toString().replaceFirst("\\r$", "");
            }
            if (mensaje.length() == MAXIMO_MENSAJE || System.nanoTime() - limite >= 0) {
                throw new IOException("El mensaje excede el tamaño o el tiempo permitido");
            }
            mensaje.append((char) caracter);
        }
        throw new IOException("La conexión terminó sin un mensaje completo");
    }

    public static String escribirSolicitud(SolicitudDocumento solicitud) {
        Documento documento = solicitud.getDocumento();
        LineaDetalle[] lineas = documento.getLineas();
        StringBuilder mensaje = new StringBuilder(String.join("|", "REGISTRAR",
                solicitud.getIdentificador().toString(), documento.getTipoDocumento().name(),
                documento.getCliente().getCedula(), TextoSeguro.codificar(documento.getCliente().getNombre()),
                documento.getMoneda().name(), documento.getTipoCambio().toPlainString(),
                documento.getPorcentajeImpuesto().toPlainString(), documento.calcularSubtotal().toPlainString(),
                documento.calcularImpuesto().toPlainString(), documento.calcularTotal().toPlainString(),
                Integer.toString(lineas.length)));
        for (LineaDetalle linea : lineas) {
            Producto producto = linea.getProducto();
            agregarProducto(mensaje, producto, linea.getCantidad());
        }
        return mensaje.toString();
    }

    public static SolicitudDocumento leerSolicitud(String mensaje) throws IOException {
        String[] campos = mensaje.split("\\|", -1);
        try {
            if (mensaje.length() > MAXIMO_MENSAJE || campos.length < 12 || !campos[0].equals("REGISTRAR")
                    || !campos[3].matches("[0-9]{9}")) {
                throw new IllegalArgumentException("Encabezado inválido");
            }
            int cantidad = Integer.parseInt(campos[11]);
            if (cantidad < 1 || (long) cantidad * 4 != campos.length - 12) {
                throw new IllegalArgumentException("Cantidad de líneas inválida");
            }
            Cliente cliente = new Cliente(campos[3], TextoSeguro.leer(campos[4]));
            Documento documento = TipoDocumento.valueOf(campos[2]).crear(cliente, decimal(campos[7]));
            documento.seleccionarMoneda(Moneda.valueOf(campos[5]), decimal(campos[6]));
            for (int indice = 12; indice < campos.length; indice += 4) {
                documento.agregarLinea(new LineaDetalle(leerProducto(campos, indice),
                        Integer.parseInt(campos[indice + 3])));
            }
            if (documento.calcularSubtotal().compareTo(decimal(campos[8])) != 0
                    || documento.calcularImpuesto().compareTo(decimal(campos[9])) != 0
                    || documento.calcularTotal().compareTo(decimal(campos[10])) != 0) {
                throw new IllegalArgumentException("Los montos no coinciden con el detalle");
            }
            return new SolicitudDocumento(identificador(campos[1]), documento);
        } catch (IllegalArgumentException excepcion) {
            throw new IOException("Solicitud inválida | " + excepcion.getMessage(), excepcion);
        }
    }

    public static String escribirConfirmacion(UUID id, ConfirmacionDocumento confirmacion) {
        if (confirmacion.fueAceptada()) {
            return "ACK|" + id + "|" + confirmacion.getNumero() + "|" + confirmacion.getFecha();
        }
        return "RECHAZADO|" + id + "|" + TextoSeguro.codificar(confirmacion.getMotivoRechazo());
    }

    public static UUID leerIdentificador(String respuesta) throws IOException {
        String[] campos = respuesta.split("\\|", 3);
        try {
            if (campos.length < 2) {
                throw new IllegalArgumentException("Falta el identificador");
            }
            return identificador(campos[1]);
        } catch (IllegalArgumentException excepcion) {
            throw new IOException("Identificador de respuesta inválido", excepcion);
        }
    }

    public static ConfirmacionDocumento leerConfirmacion(String respuesta, UUID esperado) throws IOException {
        String[] campos = respuesta.split("\\|", -1);
        if (!esperado.equals(leerIdentificador(respuesta))) {
            throw new IOException("La confirmación corresponde a otra solicitud");
        }
        try {
            if (campos.length == 4 && campos[0].equals("ACK")) {
                return ConfirmacionDocumento.aceptada(Long.parseLong(campos[2]), LocalDate.parse(campos[3]));
            }
            if (campos.length == 3 && campos[0].equals("RECHAZADO")) {
                return ConfirmacionDocumento.rechazada(TextoSeguro.leer(campos[2]));
            }
        } catch (IllegalArgumentException | DateTimeParseException excepcion) {
            throw new IOException("Confirmación inválida", excepcion);
        }
        throw new IOException("El central no devolvió una confirmación válida");
    }

    public static String escribirInventario(List<Existencia> inventario) {
        StringBuilder mensaje = new StringBuilder("INVENTARIO|" + inventario.size());
        for (Existencia existencia : inventario) {
            agregarProducto(mensaje, existencia.getProducto(), existencia.getCantidad());
        }
        return mensaje.toString();
    }

    public static List<Existencia> leerInventario(String mensaje) throws IOException {
        String[] campos = mensaje.split("\\|", -1);
        try {
            if (campos.length < 2 || !campos[0].equals("INVENTARIO")
                    || (long) Integer.parseInt(campos[1]) * 4 != campos.length - 2) {
                throw new IllegalArgumentException("Inventario incompleto");
            }
            List<Existencia> inventario = new ArrayList<>();
            for (int indice = 2; indice < campos.length; indice += 4) {
                inventario.add(new Existencia(leerProducto(campos, indice), Integer.parseInt(campos[indice + 3])));
            }
            return inventario;
        } catch (IllegalArgumentException excepcion) {
            throw new IOException("El central devolvió un inventario inválido", excepcion);
        }
    }

    private static void agregarProducto(StringBuilder mensaje, Producto producto, int cantidad) {
        mensaje.append('|').append(producto.getCodigo()).append('|')
                .append(TextoSeguro.codificar(producto.getNombre())).append('|')
                .append(producto.getPrecioUnitario().toPlainString()).append('|').append(cantidad);
    }

    private static Producto leerProducto(String[] campos, int indice) {
        if (!campos[indice].matches("[A-Za-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException("Código de producto inválido");
        }
        return new Producto(campos[indice], TextoSeguro.leer(campos[indice + 1]), decimal(campos[indice + 2]));
    }

    private static BigDecimal decimal(String campo) {
        if (!campo.matches("-?[0-9]{1,48}(\\.[0-9]{1,16})?")) {
            throw new IllegalArgumentException("Monto inválido");
        }
        return new BigDecimal(campo);
    }

    private static UUID identificador(String campo) {
        UUID id = UUID.fromString(campo);
        if (!id.toString().equals(campo)) {
            throw new IllegalArgumentException("Identificador inválido");
        }
        return id;
    }
}
