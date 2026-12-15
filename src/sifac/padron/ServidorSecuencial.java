package sifac.padron;

import java.net.ServerSocket;

/**
 * FASE 1 · un solo cliente a la vez. Aqui esta la falla que motiva el hilo.
 */
public class ServidorSecuencial {

    public static final int PUERTO = 5050;

    public static void main(String[] args) throws Exception {
        String rutaPadron = args.length > 0 ? args[0] : "PADRON_SINTETICO.txt";
        String rutaDistelec = args.length > 1 ? args[1] : "Distelec.txt";

        RepositorioPadron repo = new RepositorioPadron();
        repo.cargar(rutaPadron, rutaDistelec);
        System.out.println("[servidor] padron cargado: " + repo.cantidad() + " electores");

        int limite = args.length > 2 ? Integer.parseInt(args[2]) : Integer.MAX_VALUE;
        try (ServerSocket servidor = new ServerSocket(PUERTO)) {
            System.out.println("[servidor] escuchando en el puerto " + PUERTO);
            for (int atendidos = 0; atendidos < limite; atendidos++) {
                new AtencionCliente(servidor.accept(), repo).run();
            }
        }
        System.out.println("[servidor] cerrado");
    }
}
