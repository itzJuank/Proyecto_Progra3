package sifac.comun.logica;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import sifac.comun.datos.DiarioDocumentos;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.datos.RepositorioInventario;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.Existencia;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Producto;
import sifac.comun.entidades.SolicitudDocumento;

public class ServicioCentral {
    private static final ZoneId ZONA = ZoneId.of("America/Costa_Rica");
    private final RepositorioInventario inventario;
    private final DiarioDocumentos diario;
    private final Map<UUID, Registro> registrados = new HashMap<>();
    private long ultimoNumero;

    public ServicioCentral(RepositorioInventario inventario, DiarioDocumentos diario) throws IOException {
        this.inventario = inventario;
        this.diario = diario;
        for (String evento : diario.leer()) {
            recuperar(evento);
        }
    }

    public synchronized ConfirmacionDocumento registrar(SolicitudDocumento solicitud) throws IOException {
        UUID id = solicitud.getIdentificador();
        String mensaje = ProtocoloCentral.escribirSolicitud(solicitud);
        Registro anterior = registrados.get(id);
        if (anterior != null) {
            if (!anterior.mensaje.equals(mensaje)) {
                return ConfirmacionDocumento.rechazada("El identificador ya pertenece a otro contenido");
            }
            return anterior.confirmacion;
        }

        Documento documento = solicitud.getDocumento();
        try {
            validar(documento);
        } catch (IllegalArgumentException | IllegalStateException excepcion) {
            return ConfirmacionDocumento.rechazada(excepcion.getMessage());
        }
        long numero = Math.incrementExact(ultimoNumero);
        LocalDate fecha = LocalDate.now(ZONA);
        ConfirmacionDocumento confirmacion = ConfirmacionDocumento.aceptada(numero, fecha);
        // El diario se reemplaza antes de aplicar el cambio en memoria. Si falla, la venta sigue pendiente.
        diario.agregar(numero + "|" + fecha + "|" + mensaje);
        aplicar(solicitud, mensaje, confirmacion);
        return confirmacion;
    }

    public synchronized List<Existencia> consultarInventario() {
        List<Existencia> productos = new ArrayList<>();
        for (Producto producto : inventario.listarProductos()) {
            productos.add(new Existencia(producto, inventario.consultarExistencias(producto.getCodigo())));
        }
        return productos;
    }

    private void validar(Documento documento) {
        documento.validarEmision();
        for (LineaDetalle linea : documento.getLineas()) {
            Producto recibido = linea.getProducto();
            Producto actual = inventario.buscarPorCodigo(recibido.getCodigo());
            if (actual == null) {
                throw new IllegalArgumentException("Producto inexistente | " + recibido.getCodigo());
            }
            if (actual.getPrecioUnitario().compareTo(recibido.getPrecioUnitario()) != 0
                    || !actual.getNombre().equals(recibido.getNombre())) {
                throw new IllegalArgumentException("El catálogo cambió | " + recibido.getCodigo());
            }
        }
        if (documento.descuentaInventario()) {
            inventario.validarDescuento(documento.getLineas());
        }
    }

    private void aplicar(SolicitudDocumento solicitud, String mensaje, ConfirmacionDocumento confirmacion) {
        Documento documento = solicitud.getDocumento();
        if (documento.descuentaInventario()) {
            inventario.descontar(documento.getLineas());
        }
        documento.registrarEmision(confirmacion.getNumero(), confirmacion.getFecha());
        documento.marcarEnviado();
        registrados.put(solicitud.getIdentificador(), new Registro(mensaje, confirmacion));
        ultimoNumero = confirmacion.getNumero();
    }

    private void recuperar(String evento) throws IOException {
        String[] campos = evento.split("\\|", 3);
        try {
            if (campos.length != 3) {
                throw new IllegalArgumentException("Entrada incompleta");
            }
            long numero = Long.parseLong(campos[0]);
            SolicitudDocumento solicitud = ProtocoloCentral.leerSolicitud(campos[2]);
            if (numero != Math.incrementExact(ultimoNumero) || registrados.containsKey(solicitud.getIdentificador())) {
                throw new IllegalArgumentException("Consecutivo o solicitud repetida");
            }
            validar(solicitud.getDocumento());
            aplicar(solicitud, campos[2], ConfirmacionDocumento.aceptada(numero, LocalDate.parse(campos[1])));
        } catch (RuntimeException excepcion) {
            throw new IOException("No se pudo recuperar el registro de documentos del central", excepcion);
        }
    }

    private static class Registro {
        private final String mensaje;
        private final ConfirmacionDocumento confirmacion;

        Registro(String mensaje, ConfirmacionDocumento confirmacion) {
            this.mensaje = mensaje;
            this.confirmacion = confirmacion;
        }
    }
}
