package sifac.comun.logica;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import sifac.central.ServidorCentral;
import sifac.comun.datos.DiarioDocumentos;
import sifac.comun.datos.ProtocoloCentral;
import sifac.comun.datos.RepositorioCentralSocket;
import sifac.comun.datos.RepositorioInventarioMemoria;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.ConfirmacionDocumento;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.EstadoDocumento;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Moneda;
import sifac.comun.entidades.Producto;
import sifac.comun.entidades.SolicitudDocumento;
import sifac.comun.entidades.TipoDocumento;
import sifac.pruebas.ServidorPrueba;

public class CentralDistribuidoTest {
    private static final String HOST = "127.0.0.1";
    private static final Producto PRODUCTO = new Producto("P001", "Martillo", new BigDecimal("4000.00"));
    private static final Producto OTRO = new Producto("P002", "Tornillo", new BigDecimal("100.00"));

    @Rule
    public TemporaryFolder temporal = new TemporaryFolder();

    @Test(timeout = 12000)
    public void atiendeDosCajasConConsecutivosUnicosMientrasOtraConexionEspera() throws Exception {
        try (DiarioDocumentos diario = diario("central");
             ServidorPrueba servidor = iniciar(diario, 0);
             Socket lenta = new Socket(HOST, servidor.getPuerto())) {
            RepositorioCentralSocket caja = conectar(servidor.getPuerto());
            ConfirmacionDocumento[] ventas = venderSimultaneamente(caja, 2, 3);
            assertTrue(ventas[0].fueAceptada());
            assertTrue(ventas[1].fueAceptada());
            assertEquals(1, Math.min(ventas[0].getNumero(), ventas[1].getNumero()));
            assertEquals(2, Math.max(ventas[0].getNumero(), ventas[1].getNumero()));
            assertEquals(5, existencia(caja));
            System.out.println("TCP | Dos cajas, consecutivos 1 y 2, una tercera conexión sin solicitar");
        }
    }

    @Test(timeout = 12000)
    public void rechazaLaSobreventaSinAlterarElSiguienteConsecutivo() throws Exception {
        try (DiarioDocumentos diario = diario("central");
             ServidorPrueba servidor = iniciar(diario, 0)) {
            RepositorioCentralSocket caja = conectar(servidor.getPuerto());
            ConfirmacionDocumento[] ventas = venderSimultaneamente(caja, 7, 7);
            assertNotEquals(ventas[0].fueAceptada(), ventas[1].fueAceptada());
            assertEquals(3, existencia(caja));
            SolicitudDocumento desborda = solicitud(TipoDocumento.CONTADO, 2);
            desborda.getDocumento().agregarLinea(new LineaDetalle(OTRO, 1));
            desborda.getDocumento().agregarLinea(new LineaDetalle(PRODUCTO, 2));
            assertFalse(caja.enviar(desborda).fueAceptada());
            assertEquals(3, existencia(caja));
            assertEquals(10, caja.consultarInventario().get(1).getCantidad());
            assertEquals(2, caja.enviar(solicitud(TipoDocumento.PROFORMA, 3)).getNumero());
            System.out.println("TCP | Stock 10 y dos ventas de 7 | una aceptada, una rechazada, saldo 3");
        }
    }

    @Test(timeout = 12000)
    public void conservaConsecutivoEInventarioAlRepetirLaSolicitudDespuesDeReiniciar() throws Exception {
        SolicitudDocumento original = solicitud(TipoDocumento.CONTADO, 4);
        try (DiarioDocumentos diario = diario("central");
             ServidorPrueba servidor = iniciar(diario, 0)) {
            RepositorioCentralSocket caja = conectar(servidor.getPuerto());
            assertEquals(1, caja.enviar(original).getNumero());
            assertEquals(1, caja.enviar(original).getNumero());
            SolicitudDocumento otraVenta = solicitud(TipoDocumento.CONTADO, 2);
            ConfirmacionDocumento conflicto = caja.enviar(new SolicitudDocumento(original.getIdentificador(),
                    otraVenta.getDocumento()));
            assertFalse(conflicto.fueAceptada());
            assertEquals(6, existencia(caja));
        }
        try (DiarioDocumentos diario = diario("central");
             ServidorPrueba servidor = iniciar(diario, 0)) {
            RepositorioCentralSocket caja = conectar(servidor.getPuerto());
            assertEquals(1, caja.enviar(original).getNumero());
            assertEquals(6, existencia(caja));
            assertEquals(2, caja.enviar(solicitud(TipoDocumento.CREDITO, 1)).getNumero());
            assertEquals(5, existencia(caja));
            System.out.println("TCP | UUID repetido después de reiniciar | mismo consecutivo, un descuento");
        }
    }

    @Test(timeout = 10000)
    public void unFalloDeEscrituraConservaInventarioYConsecutivo() throws Exception {
        Path archivo = temporal.getRoot().toPath().resolve("central.txt");
        try (DiarioDocumentos diario = new DiarioDocumentos(archivo);
             ServidorPrueba servidor = iniciar(diario, 0)) {
            RepositorioCentralSocket caja = conectar(servidor.getPuerto());
            SolicitudDocumento solicitud = solicitud(TipoDocumento.CONTADO, 4);
            // El directorio temporal impide reemplazar el diario con el registro nuevo.
            Files.createDirectory(archivo);
            assertThrows(IOException.class, () -> caja.enviar(solicitud));
            assertEquals(10, existencia(caja));
            assertTrue(diario.leer().isEmpty());
            Files.delete(archivo);
            assertEquals(1, caja.enviar(solicitud).getNumero());
            assertEquals(6, existencia(caja));
            System.out.println("TCP | Fallo de escritura simulado | stock y consecutivo intactos hasta reintentar");
        }
    }

    @Test(timeout = 12000)
    public void conservaLaColaAlReiniciarCajaYReintentaCuandoVuelveElCentral() throws Exception {
        int puerto;
        try (ServerSocket reservado = new ServerSocket(0)) {
            puerto = reservado.getLocalPort();
        }
        UUID id;
        RepositorioCentralSocket destino = conectar(puerto);
        try (DiarioDocumentos diario = diario("caja");
             ServicioCaja caja = new ServicioCaja(destino, diario)) {
            id = caja.emitir(solicitud(TipoDocumento.CONTADO, 2).getDocumento());
            esperar(() -> caja.consultarAvisoEnvio() != null);
            assertEquals(1, caja.listarPendientes().length);
            assertNull(caja.consultarResultado(id));
        }
        try (DiarioDocumentos diarioCaja = diario("caja");
             ServicioCaja caja = new ServicioCaja(destino, diarioCaja)) {
            esperar(() -> caja.consultarAvisoEnvio() != null);
            assertEquals(id, caja.listarPendientes()[0].getIdentificador());
            try (DiarioDocumentos diarioCentral = diario("central");
                 ServidorPrueba central = iniciar(diarioCentral, puerto)) {
                caja.reintentar();
                esperar(() -> caja.consultarResultado(id) != null);
                assertEquals(0, caja.listarPendientes().length);
                assertEquals(1, caja.consultarResultado(id).getNumero());
                assertEquals(new BigDecimal("9040.00"), caja.calcularCierre(ServicioCaja.hoy()));
                assertArrayEquals(new EstadoDocumento[] {EstadoDocumento.BORRADOR, EstadoDocumento.EMITIDO,
                    EstadoDocumento.ENVIADO}, caja.buscarPorNumero(1).getHistorial());
                assertEquals(8, existencia(destino));
                System.out.println("TCP | Central detenido, pendiente restaurado y recibido tras Reintentar");
            }
        }
    }

    @Test(timeout = 12000)
    public void reenviaSinDuplicarCuandoElCentralGuardoPeroSePerdioElAck() throws Exception {
        try (DiarioDocumentos diarioCentral = diario("central");
             DiarioDocumentos diarioCaja = diario("caja")) {
            ServicioCentral central = new ServicioCentral(inventario(), diarioCentral);
            try (ServidorPrueba servidor = new ServidorPrueba(0, escucha -> {
                for (int intento = 1; intento <= 2; intento++) {
                    try (Socket cliente = escucha.accept();
                         BufferedReader entrada = new BufferedReader(new InputStreamReader(
                                 cliente.getInputStream(), StandardCharsets.UTF_8));
                         BufferedWriter salida = new BufferedWriter(new OutputStreamWriter(
                                 cliente.getOutputStream(), StandardCharsets.UTF_8))) {
                        cliente.setSoTimeout(3000);
                        SolicitudDocumento solicitud = ProtocoloCentral.leerSolicitud(ProtocoloCentral.leerLinea(entrada));
                        ConfirmacionDocumento confirmacion = central.registrar(solicitud);
                        if (intento == 2) {
                            ProtocoloCentral.escribirLinea(salida,
                                    ProtocoloCentral.escribirConfirmacion(solicitud.getIdentificador(), confirmacion));
                        }
                    }
                }
            }); ServicioCaja caja = new ServicioCaja(conectar(servidor.getPuerto()), diarioCaja)) {
                UUID id = caja.emitir(solicitud(TipoDocumento.CONTADO, 7).getDocumento());
                esperar(() -> caja.consultarAvisoEnvio() != null);
                assertEquals(1, caja.listarPendientes().length);
                assertEquals(3, central.consultarInventario().get(0).getCantidad());
                caja.reintentar();
                esperar(() -> caja.consultarResultado(id) != null);
                assertEquals(1, caja.consultarResultado(id).getNumero());
                assertEquals(3, central.consultarInventario().get(0).getCantidad());
                assertEquals(1, diarioCentral.leer().size());
                System.out.println("TCP | Pérdida de ACK simulada, reintento con mismo UUID, un registro");
            }
        }
    }

    @Test(timeout = 12000)
    public void enviaLosCuatroTiposYEjecutaCalculoEnDolaresSinDescontarEnCaja() throws Exception {
        try (DiarioDocumentos diarioCentral = diario("central");
             ServidorPrueba servidor = iniciar(diarioCentral, 0);
             DiarioDocumentos diarioCaja = diario("caja");
             ServicioCaja caja = new ServicioCaja(conectar(servidor.getPuerto()), diarioCaja)) {
            assertEquals(10, caja.consultarInventario().get(0).getCantidad());
            for (TipoDocumento tipo : TipoDocumento.values()) {
                Documento documento = tipo.crear(new Cliente("112340567", "Elena Núñez"), new BigDecimal("13"));
                documento.seleccionarMoneda(Moneda.USD, new BigDecimal("500"));
                caja.agregarLinea(documento, "p001", 1);
                caja.emitir(documento);
            }
            esperar(() -> caja.listarPendientes().length == 0);
            assertEquals(4, caja.listarConfirmados(ServicioCaja.hoy()).size());
            assertEquals(10, caja.consultarUltimoInventario().get(0).getCantidad());
            assertEquals(8, caja.consultarInventario().get(0).getCantidad());
            Documento factura = caja.buscarPorNumero(1);
            assertEquals(new BigDecimal("8.00"), factura.calcularSubtotal());
            assertEquals(new BigDecimal("1.04"), factura.calcularImpuesto());
            assertEquals(new BigDecimal("9.04"), factura.calcularTotal());
            assertEquals(new BigDecimal("-9.04"), caja.buscarPorNumero(3).calcularTotal());
            assertEquals(new BigDecimal("9040.00"), caja.calcularCierre(ServicioCaja.hoy()));
            assertEquals(TipoDocumento.NOTA_CREDITO, caja.listarConfirmados(ServicioCaja.hoy()).get(0)
                    .getTipoDocumento());
            assertEquals(4, diarioCentral.leer().size());
            assertTrue(diarioCentral.leer().get(0).contains("|USD|500|13|8.00|1.04|9.04|1|P001|"));
            System.out.println("TCP | Cuatro tipos y USD con tasa ficticia de prueba | saldo 8, cierre CRC 9040.00");
        }
    }

    @Test(timeout = 10000)
    public void conservaPendienteConAckAjenoYTiemposDeEsperaYLiberaSockets() throws Exception {
        try (DiarioDocumentos diario = diario("caja");
             ServidorPrueba servidor = new ServidorPrueba(0, escucha -> {
                try (Socket cliente = escucha.accept();
                     BufferedReader entrada = new BufferedReader(new InputStreamReader(
                             cliente.getInputStream(), StandardCharsets.UTF_8));
                     BufferedWriter salida = new BufferedWriter(new OutputStreamWriter(
                             cliente.getOutputStream(), StandardCharsets.UTF_8))) {
                    cliente.setSoTimeout(3000);
                    ProtocoloCentral.leerLinea(entrada);
                    ProtocoloCentral.escribirLinea(salida, "ACK|" + UUID.randomUUID() + "|1|2026-12-15");
                    assertEquals(-1, entrada.read());
                }
                try (Socket cliente = escucha.accept();
                     BufferedReader entrada = new BufferedReader(new InputStreamReader(
                             cliente.getInputStream(), StandardCharsets.UTF_8))) {
                    cliente.setSoTimeout(3000);
                    ProtocoloCentral.leerLinea(entrada);
                    assertEquals(-1, entrada.read());
                }
             }); ServicioCaja caja = new ServicioCaja(
                     new RepositorioCentralSocket(HOST, servidor.getPuerto(), 500, 200), diario)) {
            UUID id = caja.emitir(solicitud(TipoDocumento.CONTADO, 1).getDocumento());
            esperar(() -> caja.consultarAvisoEnvio() != null);
            assertEquals(1, caja.listarPendientes().length);
            assertNull(caja.consultarResultado(id));
            caja.reintentar();
            esperar(() -> caja.consultarAvisoEnvio().contains("tiempo de espera"));
            assertEquals(1, caja.listarPendientes().length);
            assertNull(caja.consultarResultado(id));
            System.out.println("TCP | ACK ajeno y espera agotada | sin confirmación, EOF observado en ambos sockets");
        }
    }

    private DiarioDocumentos diario(String nombre) throws IOException {
        Path archivo = temporal.getRoot().toPath().resolve(nombre + ".txt");
        return new DiarioDocumentos(archivo);
    }

    private static RepositorioInventarioMemoria inventario() {
        RepositorioInventarioMemoria inventario = new RepositorioInventarioMemoria();
        inventario.registrar(PRODUCTO, 10);
        inventario.registrar(OTRO, 10);
        return inventario;
    }

    private static ServidorPrueba iniciar(DiarioDocumentos diario, int puerto) throws IOException {
        ServicioCentral central = new ServicioCentral(inventario(), diario);
        return new ServidorPrueba(puerto, servidor -> ServidorCentral.escuchar(servidor, central));
    }

    private static RepositorioCentralSocket conectar(int puerto) {
        return new RepositorioCentralSocket(HOST, puerto, 1000, 3000);
    }

    private static int existencia(RepositorioCentralSocket caja) throws IOException {
        return caja.consultarInventario().get(0).getCantidad();
    }

    private static SolicitudDocumento solicitud(TipoDocumento tipo, int cantidad) {
        Documento documento = tipo.crear(new Cliente("112340567", "Elena Núñez"), new BigDecimal("13"));
        documento.agregarLinea(new LineaDetalle(PRODUCTO, cantidad));
        return new SolicitudDocumento(UUID.randomUUID(), documento);
    }

    private static ConfirmacionDocumento[] venderSimultaneamente(RepositorioCentralSocket caja,
            int primeraCantidad, int segundaCantidad) throws Exception {
        CountDownLatch inicio = new CountDownLatch(1);
        FutureTask<ConfirmacionDocumento> primera = new FutureTask<>(() -> {
            inicio.await();
            return caja.enviar(solicitud(TipoDocumento.CONTADO, primeraCantidad));
        });
        FutureTask<ConfirmacionDocumento> segunda = new FutureTask<>(() -> {
            inicio.await();
            return caja.enviar(solicitud(TipoDocumento.CREDITO, segundaCantidad));
        });
        new Thread(primera, "caja-1-prueba").start();
        new Thread(segunda, "caja-2-prueba").start();
        inicio.countDown();
        return new ConfirmacionDocumento[] {primera.get(5, TimeUnit.SECONDS), segunda.get(5, TimeUnit.SECONDS)};
    }

    private static void esperar(BooleanSupplier condicion) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condicion.getAsBoolean() && System.nanoTime() - limite < 0) {
            Thread.sleep(10);
        }
        assertTrue("La operación no terminó a tiempo", condicion.getAsBoolean());
    }
}
