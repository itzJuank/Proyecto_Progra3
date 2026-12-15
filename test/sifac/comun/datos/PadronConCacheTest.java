package sifac.comun.datos;

import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import sifac.comun.entidades.Cliente;
import sifac.comun.logica.ServicioClientes;
import sifac.padron.AtencionCliente;
import sifac.padron.RepositorioPadron;
import sifac.pruebas.ServidorPrueba;

public class PadronConCacheTest {
    @Rule
    public TemporaryFolder temporal = new TemporaryFolder();

    @Test(timeout = 15000)
    public void identificaPorTcpYDistingueInexistenteYPadronApagado() throws Exception {
        Path archivo = temporal.getRoot().toPath().resolve("caja").resolve("clientes.txt");
        List<String> avisos = new ArrayList<>();
        RepositorioPadron padron = new RepositorioPadron();
        padron.cargar("PADRON_SINTETICO.txt", "Distelec.txt");
        RepositorioClientesPadron remoto;
        String nombre;
        try (ServidorPrueba servidor = new ServidorPrueba(0, escucha -> {
            for (int i = 0; i < 2; i++) {
                Socket cliente = escucha.accept();
                Thread hilo = new Thread(new AtencionCliente(cliente, padron), "padron-integracion");
                hilo.start();
                try {
                    hilo.join(6000);
                    if (hilo.isAlive()) {
                        cliente.close();
                        throw new IOException("El hilo del padrón quedó conectado");
                    }
                } catch (InterruptedException excepcion) {
                    Thread.currentThread().interrupt();
                    throw new IOException(excepcion);
                }
            }
        })) {
            remoto = new RepositorioClientesPadron("127.0.0.1", servidor.getPuerto());
            ServicioClientes servicio = new ServicioClientes(new RepositorioClientesConCache(
                    remoto, archivo, avisos::add));
            Cliente cliente = servicio.identificar("112340567");
            nombre = cliente.getNombre();
            assertEquals("112340567", cliente.getCedula());
            assertFalse(nombre.isBlank());
            IllegalArgumentException inexistente = assertThrows(IllegalArgumentException.class,
                    () -> servicio.identificar("999999999"));
            assertTrue(inexistente.getMessage().contains("no registrado"));
            assertTrue(avisos.isEmpty());
            assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(archivo));
            assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(archivo.getParent()));
        }

        ServicioClientes reabierto = new ServicioClientes(new RepositorioClientesConCache(remoto,
                archivo, avisos::add));
        assertEquals(nombre, reabierto.identificar("112340567").getNombre());
        assertEquals(1, avisos.size());
        assertTrue(avisos.get(0).contains("datos almacenados"));
        ServicioPadronException desconocido = assertThrows(ServicioPadronException.class,
                () -> reabierto.identificar("999999999"));
        assertTrue(desconocido.getMessage().contains("no se puede verificar"));
        assertThrows(IllegalArgumentException.class, () -> reabierto.identificar("12"));
        System.out.println("Padrón TCP | existente, inexistente, caché reabierta y cédula sin caché");
    }

    @Test
    public void respuestaNotFoundVigenteRetiraLaEntradaDeLaCache() throws Exception {
        Path archivo = temporal.getRoot().toPath().resolve("clientes.txt");
        String cedula = "112340567";
        RepositorioClientesConCache primero = new RepositorioClientesConCache(
                id -> new Cliente(id, "Cliente de prueba"), archivo, mensaje -> {});
        assertNotNull(primero.buscarPorCedula(cedula));
        RepositorioClientesConCache consultado = new RepositorioClientesConCache(
                id -> null, archivo, mensaje -> {});
        assertNull(consultado.buscarPorCedula(cedula));
        RepositorioClientesConCache sinRed = new RepositorioClientesConCache(id -> {
            throw new ServicioPadronException("Padrón fuera de servicio", new IOException("Prueba"));
        }, archivo, mensaje -> {});
        assertThrows(ServicioPadronException.class, () -> sinRed.buscarPorCedula(cedula));
    }
}
