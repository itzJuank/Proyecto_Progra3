package sifac.central;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.file.Path;
import sifac.comun.datos.DiarioDocumentos;
import sifac.comun.datos.RepositorioInventarioMemoria;
import sifac.comun.logica.ServicioCentral;

public class ServidorCentral {
    public static void main(String[] argumentos) {
        try {
            int puerto = argumentos.length > 0 ? Integer.parseInt(argumentos[0]) : 5052;
            Path carpeta = Path.of(System.getProperty("sifac.datos",
                    Path.of(System.getProperty("user.home"), ".sifac").toString()));
            Path archivo = argumentos.length > 1 ? Path.of(argumentos[1])
                    : carpeta.resolve("central").resolve("documentos.txt");
            try (DiarioDocumentos diario = new DiarioDocumentos(archivo);
                 ServerSocket servidor = new ServerSocket(puerto)) {
                ServicioCentral central = new ServicioCentral(
                        RepositorioInventarioMemoria.crearCatalogoDemostracion(), diario);
                System.out.println("SIFAC | Central escuchando en " + servidor.getLocalPort());
                escuchar(servidor, central);
            }
        } catch (IOException | IllegalArgumentException excepcion) {
            System.err.println("No se pudo iniciar el central | " + excepcion.getMessage());
        }
    }

    public static void escuchar(ServerSocket servidor, ServicioCentral central) throws IOException {
        int numeroHilo = 0;
        while (!servidor.isClosed()) {
            try {
                Socket cliente = servidor.accept();
                new Thread(new AtencionCaja(cliente, central), "central-caja-" + ++numeroHilo).start();
            } catch (SocketException excepcion) {
                if (!servidor.isClosed()) {
                    throw excepcion;
                }
            }
        }
    }
}
