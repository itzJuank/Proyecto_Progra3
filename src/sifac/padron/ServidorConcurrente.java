package sifac.padron;

import java.net.ServerSocket;
import java.net.Socket;

/**
 * FASE 2 · un hilo por cliente.
 */
public class ServidorConcurrente {

    public static final int PUERTO = 5051;

    public static void main(String[] args) throws Exception {
        String rutaPadron = args.length > 0 ? args[0] : "PADRON_SINTETICO.txt";
        String rutaDistelec = args.length > 1 ? args[1] : "Distelec.txt";
        int limite = args.length > 2 ? Integer.parseInt(args[2]) : Integer.MAX_VALUE;
        int puerto = args.length > 3 ? Integer.parseInt(args[3]) : PUERTO;

        RepositorioPadron repo = new RepositorioPadron();
        repo.cargar(rutaPadron, rutaDistelec);
        System.out.println("[servidor] padron cargado: " + repo.cantidad() + " electores");

        try (ServerSocket servidor = new ServerSocket(puerto)) {
            System.out.println("[servidor] escuchando en el puerto " + servidor.getLocalPort());
            for (int n = 0; n < limite; n++) {
                Socket cliente = servidor.accept();
                Thread hilo = new Thread(new AtencionCliente(cliente, repo), "padron-cliente-" + (n + 1));
                hilo.start();
            }
        }
        System.out.println("[servidor] no acepta mas conexiones");
    }
}
