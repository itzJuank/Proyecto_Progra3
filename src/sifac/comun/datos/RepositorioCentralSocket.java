package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Existencia;
import sifac.comun.entidades.SolicitudDocumento;

public class RepositorioCentralSocket implements RepositorioCentral {
    private final String host;
    private final int puerto;
    private final int conexionMs;
    private final int lecturaMs;

    public RepositorioCentralSocket(String host, int puerto) {
        this(host, puerto, 2500, 4500);
    }

    public RepositorioCentralSocket(String host, int puerto, int conexionMs, int lecturaMs) {
        if (host == null || host.isBlank() || puerto < 1 || puerto > 65535
                || conexionMs <= 0 || lecturaMs <= 0) {
            throw new IllegalArgumentException("Configuración del central inválida");
        }
        this.host = host;
        this.puerto = puerto;
        this.conexionMs = conexionMs;
        this.lecturaMs = lecturaMs;
    }

    @Override
    public ConfirmacionDocumento enviar(SolicitudDocumento solicitud) throws IOException {
        String respuesta = intercambiar(ProtocoloCentral.escribirSolicitud(solicitud));
        return ProtocoloCentral.leerConfirmacion(respuesta, solicitud.getIdentificador());
    }

    @Override
    public List<Existencia> consultarInventario() throws IOException {
        return ProtocoloCentral.leerInventario(intercambiar(ProtocoloCentral.CONSULTAR_INVENTARIO));
    }

    private String intercambiar(String mensaje) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), conexionMs);
            socket.setSoTimeout(lecturaMs);
            try (BufferedReader entrada = new BufferedReader(new InputStreamReader(
                         socket.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter salida = new BufferedWriter(new OutputStreamWriter(
                         socket.getOutputStream(), StandardCharsets.UTF_8))) {
                ProtocoloCentral.escribirLinea(salida, mensaje);
                return ProtocoloCentral.leerLinea(entrada);
            }
        } catch (SocketTimeoutException excepcion) {
            throw new IOException("Se agotó el tiempo de espera del central", excepcion);
        } catch (IOException excepcion) {
            throw new IOException("No se pudo completar la conexión con el central", excepcion);
        }
    }
}
