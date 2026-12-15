package sifac.caja;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Supplier;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import sifac.comun.datos.CacheTipoCambio;
import sifac.comun.datos.DiarioDocumentos;
import sifac.comun.datos.RepositorioCentralSocket;
import sifac.comun.datos.RepositorioClientesConCache;
import sifac.comun.datos.RepositorioClientesPadron;
import sifac.comun.datos.RepositorioTipoCambioBccr;
import sifac.comun.datos.ServicioPadronException;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.Existencia;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Moneda;
import sifac.comun.entidades.SolicitudDocumento;
import sifac.comun.entidades.TipoCambio;
import sifac.comun.entidades.TipoDocumento;
import sifac.comun.logica.ServicioCaja;
import sifac.comun.logica.ServicioClientes;
import sifac.comun.logica.ServicioTipoCambio;

public class VentanaCaja {
    private static final String TITULO = "SIFAC";
    private static final String[] MENU = {
        "Nuevo documento", "Consultar cliente", "Consultar inventario", "Consultar tipo de cambio",
        "Documentos pendientes", "Reintentar envío", "Confirmados de hoy por monto",
        "Buscar por consecutivo", "Historial por solicitud", "Cierre de caja", "Salir"
    };
    private static final String[] EDICION = {
        "Agregar producto", "Deshacer última línea", "Ver borrador", "Emitir", "Descartar borrador"
    };
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss z")
            .withZone(ZoneId.of("America/Costa_Rica"));
    private final ServicioClientes clientes;
    private final ServicioTipoCambio cambios;
    private final ServicioCaja caja;
    private final String nombreCaja;

    private VentanaCaja(String nombreCaja, ServicioClientes clientes, ServicioTipoCambio cambios,
            ServicioCaja caja) {
        this.nombreCaja = nombreCaja;
        this.clientes = clientes;
        this.cambios = cambios;
        this.caja = caja;
    }

    public static void main(String[] argumentos) {
        try {
            String nombreCaja = argumento(argumentos, 0, "caja-1");
            if (!nombreCaja.matches("[A-Za-z0-9_-]{1,40}")) {
                throw new IllegalArgumentException("Usa letras, números, guion o subrayado para el nombre de la caja.");
            }
            String hostPadron = argumento(argumentos, 1, "localhost");
            int puertoPadron = Integer.parseInt(argumento(argumentos, 2, "5051"));
            String hostCentral = argumento(argumentos, 3, "localhost");
            int puertoCentral = Integer.parseInt(argumento(argumentos, 4, "5052"));
            Path datos = Path.of(System.getProperty("sifac.datos",
                    Path.of(System.getProperty("user.home"), ".sifac").toString()));
            Path carpetaCaja = datos.resolve("cajas").resolve(nombreCaja);
            try (DiarioDocumentos diario = new DiarioDocumentos(carpetaCaja.resolve("documentos.txt"));
                 ServicioCaja caja = new ServicioCaja(new RepositorioCentralSocket(hostCentral, puertoCentral),
                         diario)) {
                ServicioClientes clientes = new ServicioClientes(new RepositorioClientesConCache(
                        new RepositorioClientesPadron(hostPadron, puertoPadron),
                        carpetaCaja.resolve("padron.txt"), VentanaCaja::avisar));
                ServicioTipoCambio cambios = new ServicioTipoCambio(() -> {
                    try {
                        return RepositorioTipoCambioBccr.desdeEntorno().consultar();
                    } catch (IllegalArgumentException excepcion) {
                        throw new IOException("Configuración del BCCR inválida", excepcion);
                    }
                }, new CacheTipoCambio(carpetaCaja.resolve("tipo-cambio.txt")), VentanaCaja::avisar);
                new VentanaCaja(nombreCaja, clientes, cambios, caja).ejecutar();
            }
        } catch (InterruptedException excepcion) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException | IllegalStateException excepcion) {
            avisar(excepcion.getMessage());
        }
    }

    private static String argumento(String[] argumentos, int indice, String defecto) {
        return argumentos.length > indice ? argumentos[indice] : defecto;
    }

    private void ejecutar() {
        BigDecimal porcentaje = pedirImpuesto();
        if (porcentaje == null) {
            return;
        }
        while (true) {
            String mensaje = nombreCaja + " | En cola " + caja.listarPendientes().length;
            String problema = caja.consultarAvisoEnvio();
            if (problema != null) {
                mensaje += "\nEnvío en espera. " + problema;
            }
            String opcion = elegir(mensaje, MENU);
            if (opcion == null || opcion.equals("Salir")) {
                return;
            }
            try {
                atenderOpcion(opcion, porcentaje);
            } catch (IOException | ServicioPadronException | IllegalArgumentException
                    | IllegalStateException excepcion) {
                avisar(excepcion.getMessage());
            }
        }
    }

    private void atenderOpcion(String opcion, BigDecimal porcentaje) throws IOException {
        LocalDate hoy = ServicioCaja.hoy();
        switch (opcion) {
            case "Nuevo documento" -> nuevoDocumento(porcentaje);
            case "Consultar cliente" -> consultarCliente();
            case "Consultar inventario" -> mostrarInventario();
            case "Consultar tipo de cambio" -> consultarTasa();
            case "Documentos pendientes" -> mostrarPendientes();
            case "Reintentar envío" -> {
                caja.reintentar();
                informar("El hilo de envío revisará los documentos pendientes.");
            }
            case "Confirmados de hoy por monto" -> mostrarConfirmados(hoy);
            case "Buscar por consecutivo" -> buscarConfirmado();
            case "Historial por solicitud" -> mostrarHistorial();
            case "Cierre de caja" -> informar("Cierre de " + nombreCaja + " | " + hoy
                    + "\nTotal confirmado equivalente en CRC " + caja.calcularCierre(hoy).toPlainString()
                    + "\nSolicitudes pendientes " + caja.listarPendientes().length);
            default -> throw new IllegalArgumentException("Opción inválida");
        }
    }

    private Cliente consultarCliente() {
        String cedula = pedir("Cédula de nueve dígitos");
        if (cedula == null) {
            return null;
        }
        Cliente cliente = clientes.identificar(cedula);
        informar("Cliente " + cliente.getNombre());
        return cliente;
    }

    private void nuevoDocumento(BigDecimal porcentaje) throws IOException {
        Cliente cliente = consultarCliente();
        if (cliente == null) {
            return;
        }
        TipoDocumento tipo = elegir("Tipo de documento", TipoDocumento.values());
        if (tipo == null) {
            return;
        }
        Moneda moneda = elegir("Moneda de facturación", Moneda.values());
        if (moneda == null) {
            return;
        }
        Documento documento = tipo.crear(cliente, porcentaje);
        if (moneda == Moneda.USD) {
            try {
                documento.seleccionarMoneda(moneda, consultarTasa().getColonesPorDolar());
            } catch (IOException excepcion) {
                if (!confirmar(excepcion.getMessage() + "\n¿Continuar este documento en colones?")) {
                    return;
                }
            }
        }
        editar(documento);
    }

    private void editar(Documento documento) {
        while (true) {
            String opcion = elegir(resumen(documento), EDICION);
            if (opcion == null || opcion.equals("Descartar borrador")) {
                if (documento.getLineas().length == 0 || confirmar("¿Descartar el borrador?")) {
                    return;
                }
                continue;
            }
            try {
                switch (opcion) {
                    case "Agregar producto" -> agregarProducto(documento);
                    case "Deshacer última línea" -> documento.deshacerLinea();
                    case "Ver borrador" -> informar(detalle(documento));
                    case "Emitir" -> {
                        UUID id = caja.emitir(documento);
                        informar("Documento encolado para enviar al central.\nSolicitud " + id);
                        return;
                    }
                    default -> throw new IllegalArgumentException("Opción inválida");
                }
            } catch (IOException | IllegalArgumentException | IllegalStateException excepcion) {
                avisar(excepcion.getMessage());
            }
        }
    }

    private void agregarProducto(Documento documento) throws IOException {
        String codigo = pedir("Código de producto");
        if (codigo == null) {
            return;
        }
        String cantidad = pedir("Cantidad entera mayor que cero");
        if (cantidad != null) {
            try {
                caja.agregarLinea(documento, codigo, Integer.parseInt(cantidad));
            } catch (NumberFormatException excepcion) {
                throw new IllegalArgumentException("Ingresa una cantidad entera.");
            }
        }
    }

    private TipoCambio consultarTasa() throws IOException {
        TipoCambio tasa = cambios.consultar();
        String mensaje = "Tipo de cambio de venta CRC por USD " + tasa.getColonesPorDolar().toPlainString()
                + "\nFecha del indicador " + tasa.getFechaIndicador()
                + "\nÚltima consulta exitosa " + HORA.format(tasa.getFechaConsulta());
        if (tasa.esAlmacenado()) {
            avisar("BCCR no disponible. Se usa el tipo de cambio almacenado.\n" + mensaje);
        } else {
            informar(mensaje);
        }
        return tasa;
    }

    private void mostrarInventario() throws IOException {
        List<Existencia> productos;
        try {
            productos = caja.consultarInventario();
        } catch (IOException excepcion) {
            productos = caja.consultarUltimoInventario();
            if (productos.isEmpty()) {
                throw excepcion;
            }
            avisar("Central no disponible. Se muestra la última consulta de esta sesión.");
        }
        StringBuilder mensaje = new StringBuilder("Inventario en colones\n");
        for (Existencia dato : productos) {
            mensaje.append(dato.getProducto().getCodigo()).append(" | ").append(dato.getProducto().getNombre())
                    .append(" | CRC ").append(dato.getProducto().getPrecioUnitario().toPlainString())
                    .append(" | Unidades ").append(dato.getCantidad()).append('\n');
        }
        informar(mensaje.toString());
    }

    private void mostrarPendientes() {
        StringBuilder mensaje = new StringBuilder();
        for (SolicitudDocumento solicitud : caja.listarPendientes()) {
            mensaje.append(solicitud.getIdentificador()).append(" | ")
                    .append(resumen(solicitud.getDocumento())).append('\n');
        }
        if (mensaje.isEmpty()) {
            mensaje.append("No hay documentos pendientes.");
        }
        String problema = caja.consultarAvisoEnvio();
        if (problema != null) {
            mensaje.append("\n").append(problema).append("\nUsa Reintentar envío para volver a intentarlo.");
        }
        informar(mensaje.toString());
    }

    private void mostrarConfirmados(LocalDate fecha) {
        StringBuilder mensaje = new StringBuilder();
        for (Documento documento : caja.listarConfirmados(fecha)) {
            mensaje.append(resumen(documento)).append(" | Equivalente CRC ")
                    .append(documento.calcularTotalColones().toPlainString()).append('\n');
        }
        informar(mensaje.isEmpty() ? "No hay documentos confirmados hoy." : mensaje.toString());
    }

    private void buscarConfirmado() {
        String numero = pedir("Consecutivo asignado por el central");
        if (numero == null) {
            return;
        }
        Documento documento;
        try {
            documento = caja.buscarPorNumero(Long.parseLong(numero));
        } catch (NumberFormatException excepcion) {
            throw new IllegalArgumentException("Ingresa un consecutivo entero.");
        }
        informar(documento == null ? "Consecutivo sin documento confirmado en esta caja." : detalle(documento));
    }

    private void mostrarHistorial() {
        List<SolicitudDocumento> solicitudes = caja.listarSolicitudes();
        if (solicitudes.isEmpty()) {
            informar("Esta caja todavía no tiene solicitudes.");
            return;
        }
        UUID[] ids = solicitudes.stream().map(SolicitudDocumento::getIdentificador).toArray(UUID[]::new);
        UUID id = elegir("Solicitud a consultar", ids);
        for (SolicitudDocumento solicitud : solicitudes) {
            if (solicitud.getIdentificador().equals(id)) {
                ConfirmacionDocumento resultado = caja.consultarResultado(id);
                String mensaje = detalle(solicitud.getDocumento());
                if (resultado != null && !resultado.fueAceptada()) {
                    mensaje += "\nMotivo del rechazo " + resultado.getMotivoRechazo();
                }
                informar(mensaje);
                return;
            }
        }
    }

    private static String resumen(Documento documento) {
        String id = documento.getNumero() > 0 ? "N.º " + documento.getNumero() : documento.getEstado().name();
        return id + " | " + documento.getTipo() + " | " + documento.getMoneda()
                + " " + documento.calcularTotal().toPlainString();
    }

    private static String detalle(Documento documento) {
        StringBuilder mensaje = new StringBuilder(resumen(documento)).append("\nCliente ")
                .append(documento.getCliente().getNombre()).append('\n');
        for (LineaDetalle linea : documento.getLineas()) {
            mensaje.append(linea.getProducto().getCodigo()).append(" | ").append(linea.getProducto().getNombre())
                    .append(" | Cantidad ").append(linea.getCantidad()).append('\n');
        }
        mensaje.append("Subtotal ").append(documento.calcularSubtotal().toPlainString())
                .append("\nImpuesto ").append(documento.calcularImpuesto().toPlainString())
                .append("\nTotal ").append(documento.calcularTotal().toPlainString())
                .append(' ').append(documento.getMoneda());
        if (documento.getMoneda() == Moneda.USD) {
            mensaje.append("\nTipo de cambio CRC por USD ").append(documento.getTipoCambio().toPlainString());
        }
        return mensaje.append("\nHistorial ").append(Arrays.toString(documento.getHistorial())).toString();
    }

    private static BigDecimal pedirImpuesto() {
        while (true) {
            String valor = pedir("Porcentaje de impuesto de la sesión");
            if (valor == null || valor.matches("[0-9]{1,16}([.,][0-9]{1,12})?")) {
                return valor == null ? null : new BigDecimal(valor.replace(',', '.'));
            }
            avisar("Ingresa un porcentaje válido mayor o igual a cero.");
        }
    }

    private static String pedir(String mensaje) {
        String entrada = dialogo(() -> JOptionPane.showInputDialog(null, mensaje, TITULO,
                JOptionPane.QUESTION_MESSAGE));
        return entrada == null ? null : entrada.strip();
    }

    @SuppressWarnings("unchecked")
    private static <T> T elegir(String mensaje, T[] opciones) {
        return (T) dialogo(() -> JOptionPane.showInputDialog(null, mensaje, TITULO,
                JOptionPane.QUESTION_MESSAGE, null, opciones, opciones[0]));
    }

    private static boolean confirmar(String mensaje) {
        return dialogo(() -> JOptionPane.showConfirmDialog(null, mensaje, TITULO,
                JOptionPane.YES_NO_OPTION)) == JOptionPane.YES_OPTION;
    }

    private static void informar(String mensaje) {
        mostrar(mensaje, JOptionPane.INFORMATION_MESSAGE);
    }

    private static void avisar(String mensaje) {
        mostrar(mensaje, JOptionPane.WARNING_MESSAGE);
    }

    private static void mostrar(String mensaje, int tipo) {
        dialogo(() -> {
            JOptionPane.showMessageDialog(null, mensaje, TITULO, tipo);
            return null;
        });
    }

    // Los diálogos corren en Swing. El hilo de la caja hace las consultas de red.
    private static <T> T dialogo(Supplier<T> accion) {
        FutureTask<T> tarea = new FutureTask<>(accion::get);
        try {
            SwingUtilities.invokeAndWait(tarea);
            return tarea.get();
        } catch (InterruptedException excepcion) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió la interfaz de caja", excepcion);
        } catch (InvocationTargetException | ExecutionException excepcion) {
            throw new IllegalStateException("No se pudo mostrar la interfaz de caja", excepcion);
        }
    }
}
