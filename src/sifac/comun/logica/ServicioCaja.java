package sifac.comun.logica;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import sifac.comun.datos.DiarioDocumentos;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.datos.RepositorioCentral;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.Existencia;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.SolicitudDocumento;
import sifac.comun.estructuras.Cola;

public class ServicioCaja implements AutoCloseable {
    private static final ZoneId ZONA = ZoneId.of("America/Costa_Rica");
    private final RepositorioCentral central;
    private final DiarioDocumentos diario;
    private final Cola<SolicitudDocumento> pendientes = new Cola<>();
    private final Map<UUID, SolicitudDocumento> solicitudes = new LinkedHashMap<>();
    private final Map<UUID, ConfirmacionDocumento> resultados = new HashMap<>();
    private final Thread consumidor;
    private List<Existencia> inventario = List.of();
    private boolean cerrando;
    private long reintentos;
    private String avisoEnvio;

    public ServicioCaja(RepositorioCentral central, DiarioDocumentos diario) throws IOException {
        this.central = central;
        this.diario = diario;
        recuperar();
        consumidor = new Thread(this::procesarEnvios, "envio-central");
        consumidor.start();
    }

    public static LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    public List<Existencia> consultarInventario() throws IOException {
        List<Existencia> reciente = List.copyOf(central.consultarInventario());
        synchronized (this) {
            inventario = reciente;
        }
        return reciente;
    }

    public synchronized List<Existencia> consultarUltimoInventario() {
        return inventario;
    }

    public void agregarLinea(Documento documento, String codigo, int cantidad) throws IOException {
        List<Existencia> vista = consultarUltimoInventario();
        if (vista.isEmpty()) {
            vista = consultarInventario();
        }
        for (Existencia existencia : vista) {
            if (existencia.getProducto().getCodigo().equalsIgnoreCase(codigo)) {
                documento.agregarLinea(new LineaDetalle(existencia.getProducto(), cantidad));
                return;
            }
        }
        throw new IllegalArgumentException("Producto inexistente | " + codigo);
    }

    public synchronized UUID emitir(Documento documento) throws IOException {
        if (cerrando) {
            throw new IllegalStateException("La caja está cerrada");
        }
        synchronized (documento) {
            documento.validarEmision();
            UUID id = UUID.randomUUID();
            SolicitudDocumento solicitud = new SolicitudDocumento(id, documento);
            String mensaje = ProtocoloCentral.escribirSolicitud(solicitud);
            ProtocoloCentral.leerSolicitud(mensaje);
            LocalDate fecha = hoy();
            diario.agregar("PENDIENTE|" + fecha + "|" + mensaje);
            documento.registrarPendiente(fecha);
            solicitudes.put(id, solicitud);
            pendientes.encolar(solicitud);
            return id;
        }
    }

    public synchronized SolicitudDocumento[] listarPendientes() {
        return pendientes.copiar(new SolicitudDocumento[0]);
    }

    public synchronized List<SolicitudDocumento> listarSolicitudes() {
        return new ArrayList<>(solicitudes.values());
    }

    public synchronized ConfirmacionDocumento consultarResultado(UUID id) {
        return resultados.get(id);
    }

    public synchronized String consultarAvisoEnvio() {
        return avisoEnvio;
    }

    public synchronized void reintentar() {
        reintentos++;
        notifyAll();
    }

    public synchronized List<Documento> listarConfirmados(LocalDate fecha) {
        return ConsultasDocumentos.listarDelDia(confirmados(), fecha);
    }

    public synchronized Documento buscarPorNumero(long numero) {
        return ConsultasDocumentos.buscarPorNumero(confirmados(), numero);
    }

    public synchronized BigDecimal calcularCierre(LocalDate fecha) {
        return ConsultasDocumentos.calcularCierre(listarConfirmados(fecha));
    }

    private List<Documento> confirmados() {
        List<Documento> documentos = new ArrayList<>();
        for (SolicitudDocumento solicitud : solicitudes.values()) {
            ConfirmacionDocumento resultado = resultados.get(solicitud.getIdentificador());
            if (resultado != null && resultado.fueAceptada()) {
                documentos.add(solicitud.getDocumento());
            }
        }
        return documentos;
    }

    private void procesarEnvios() {
        try {
            SolicitudDocumento solicitud;
            while ((solicitud = pendientes.esperarPrimero()) != null) {
                long intento;
                synchronized (this) {
                    if (cerrando) {
                        return;
                    }
                    intento = reintentos;
                }
                try {
                    ConfirmacionDocumento resultado = central.enviar(solicitud);
                    confirmar(solicitud, resultado);
                } catch (IOException excepcion) {
                    esperarReintento(intento, excepcion);
                }
            }
        } catch (InterruptedException excepcion) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void confirmar(SolicitudDocumento solicitud, ConfirmacionDocumento resultado)
            throws IOException {
        if (resultado == null || (resultado.fueAceptada() && buscarPorNumero(resultado.getNumero()) != null)) {
            throw new IOException("El central devolvió una confirmación inválida o repetida");
        }
        diario.agregar(ProtocoloCentral.escribirConfirmacion(solicitud.getIdentificador(), resultado));
        aplicarResultado(solicitud, resultado);
        pendientes.desencolar();
        avisoEnvio = null;
    }

    private synchronized void esperarReintento(long intento, IOException excepcion)
            throws InterruptedException {
        avisoEnvio = excepcion.getMessage();
        while (!cerrando && reintentos == intento) {
            wait();
        }
    }

    private void aplicarResultado(SolicitudDocumento solicitud, ConfirmacionDocumento resultado) {
        Documento documento = solicitud.getDocumento();
        if (resultado.fueAceptada()) {
            documento.confirmarEnvio(resultado.getNumero(), resultado.getFecha());
        } else {
            documento.rechazarEnvio();
        }
        resultados.put(solicitud.getIdentificador(), resultado);
    }

    private void recuperar() throws IOException {
        try {
            for (String evento : diario.leer()) {
                if (evento.startsWith("PENDIENTE|")) {
                    String[] campos = evento.split("\\|", 3);
                    if (campos.length != 3) {
                        throw new IOException("Solicitud pendiente incompleta");
                    }
                    SolicitudDocumento solicitud = ProtocoloCentral.leerSolicitud(campos[2]);
                    if (solicitudes.putIfAbsent(solicitud.getIdentificador(), solicitud) != null) {
                        throw new IOException("Solicitud pendiente repetida");
                    }
                    solicitud.getDocumento().registrarPendiente(LocalDate.parse(campos[1]));
                } else {
                    UUID id = ProtocoloCentral.leerIdentificador(evento);
                    SolicitudDocumento solicitud = solicitudes.get(id);
                    if (solicitud == null || resultados.containsKey(id)) {
                        throw new IOException("Respuesta sin solicitud pendiente");
                    }
                    aplicarResultado(solicitud, ProtocoloCentral.leerConfirmacion(evento, id));
                }
            }
        } catch (DateTimeParseException | IllegalArgumentException | IllegalStateException excepcion) {
            throw new IOException("No se pudo recuperar el diario de la caja", excepcion);
        }
        for (SolicitudDocumento solicitud : solicitudes.values()) {
            if (!resultados.containsKey(solicitud.getIdentificador())) {
                pendientes.encolar(solicitud);
            }
        }
    }

    @Override
    public void close() throws InterruptedException {
        synchronized (this) {
            cerrando = true;
            pendientes.cerrar();
            notifyAll();
        }
        consumidor.join();
    }
}
