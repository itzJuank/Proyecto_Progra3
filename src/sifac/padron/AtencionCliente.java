package sifac.padron;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** FASE 2 · lo que corre DENTRO de cada hilo. Implementa Runnable, no extiende Thread. */
public class AtencionCliente implements Runnable {

    private final Socket socket;
    private final RepositorioPadron repo;

    public AtencionCliente(Socket socket, RepositorioPadron repo) {
        this.socket = socket;
        this.repo = repo;
    }

    @Override
    public void run() {
        String yo = Thread.currentThread().getName();
        try (socket;
             BufferedReader entrada = new BufferedReader(new InputStreamReader(
                     socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter salida = new BufferedWriter(new OutputStreamWriter(
                     socket.getOutputStream(), StandardCharsets.UTF_8))) {
            socket.setSoTimeout(5000);
            System.out.println("[" + yo + "] atendiendo");
            String cedula;
            while ((cedula = entrada.readLine()) != null) {
                if (cedula.equals("SALIR")) break;
                Thread.sleep(1500);
                String numero = cedula.trim();
                Elector e = numero.matches("[0-9]{9}") ? repo.buscarBinaria(numero) : null;
                salida.write(e == null ? "NOTFOUND"
                        : "OK|" + e.getCedula() + "|" + e.getNombreCompleto()
                          + "|" + repo.ubicacionDe(e) + "|junta " + e.getJunta());
                salida.newLine();
                salida.flush();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            System.out.println("[" + yo + "] error: " + ex.getMessage());
        } finally {
            System.out.println("[" + yo + "] termino");
        }
    }
}
