package sifac.padron;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

public class ClienteConsulta {
    public static void main(String[] args) throws Exception {
        String etiqueta = args.length > 0 ? args[0] : "CLIENTE";
        int    puerto   = args.length > 1 ? Integer.parseInt(args[1]) : 5051;

        String[] cedulas = args.length > 2
                ? java.util.Arrays.copyOfRange(args, 2, args.length)
                : new String[] { "104560789", "112340567", "999999999" };

        long t0 = System.currentTimeMillis();

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", puerto), 2500);
            socket.setSoTimeout(4500);
            try (BufferedReader entrada = new BufferedReader(new InputStreamReader(
                         socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter salida = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8)) {
                for (String cedula : cedulas) {
                    salida.println(cedula);
                    String respuesta = entrada.readLine();
                    if (respuesta == null) {
                        throw new IOException("El padrón cerró sin responder");
                    }
                    long ms = System.currentTimeMillis() - t0;
                    System.out.printf("%-10s t=%5d ms  %s -> %s%n", etiqueta, ms, cedula, respuesta);
                }
                salida.println("SALIR");
            }
        }
    }
}
