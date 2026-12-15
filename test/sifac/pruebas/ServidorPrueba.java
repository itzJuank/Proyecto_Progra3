package sifac.pruebas;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public class ServidorPrueba implements AutoCloseable {
    @FunctionalInterface
    public interface TareaServidor {
        void ejecutar(ServerSocket servidor) throws IOException;
    }

    private final ServerSocket servidor;
    private final FutureTask<Void> tarea;

    public ServidorPrueba(int puerto, TareaServidor atencion) throws IOException {
        servidor = new ServerSocket();
        try {
            servidor.setReuseAddress(true);
            servidor.bind(new InetSocketAddress("127.0.0.1", puerto));
        } catch (IOException excepcion) {
            servidor.close();
            throw excepcion;
        }
        tarea = new FutureTask<>(() -> {
            atencion.ejecutar(servidor);
            return null;
        });
        Thread hilo = new Thread(tarea, "servidor-prueba");
        hilo.setDaemon(true);
        hilo.start();
    }

    public int getPuerto() {
        return servidor.getLocalPort();
    }

    @Override
    public void close() throws Exception {
        servidor.close();
        try {
            tarea.get(7, TimeUnit.SECONDS);
        } catch (ExecutionException excepcion) {
            throw new AssertionError("Fallo del servidor de prueba", excepcion.getCause());
        }
    }
}
