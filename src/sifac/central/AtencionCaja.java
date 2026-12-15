package sifac.central;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.SolicitudDocumento;
import sifac.comun.logica.ServicioCentral;

class AtencionCaja implements Runnable {
    private final Socket socket;
    private final ServicioCentral central;

    AtencionCaja(Socket socket, ServicioCentral central) {
        this.socket = socket;
        this.central = central;
    }

    @Override
    public void run() {
        try (socket;
             BufferedReader entrada = new BufferedReader(new InputStreamReader(
                     socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter salida = new BufferedWriter(new OutputStreamWriter(
                     socket.getOutputStream(), StandardCharsets.UTF_8))) {
            socket.setSoTimeout(5000);
            String peticion = ProtocoloCentral.leerLinea(entrada);
            ProtocoloCentral.escribirLinea(salida, responder(peticion));
        } catch (IOException | RuntimeException excepcion) {
            System.out.println(Thread.currentThread().getName()
                    + " | Conexión de caja finalizada | " + excepcion.getClass().getSimpleName());
        }
    }

    private String responder(String peticion) {
        if (peticion.equals(ProtocoloCentral.CONSULTAR_INVENTARIO)) {
            return ProtocoloCentral.escribirInventario(central.consultarInventario());
        }
        SolicitudDocumento solicitud;
        try {
            solicitud = ProtocoloCentral.leerSolicitud(peticion);
        } catch (IOException excepcion) {
            return "ERROR|SOLICITUD";
        }
        try {
            ConfirmacionDocumento confirmacion = central.registrar(solicitud);
            System.out.println(Thread.currentThread().getName() + " | "
                    + (confirmacion.fueAceptada() ? "Confirmado " + confirmacion.getNumero() : "Rechazado"));
            return ProtocoloCentral.escribirConfirmacion(solicitud.getIdentificador(), confirmacion);
        } catch (IOException excepcion) {
            System.err.println("No se pudo guardar el documento en el central");
            return "ERROR|ALMACENAMIENTO";
        }
    }
}
