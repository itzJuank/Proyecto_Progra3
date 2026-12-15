package sifac.comun.datos;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import sifac.comun.entidades.Cliente;
import sifac.comun.entidades.Documento;
import sifac.comun.entidades.FacturaContado;
import sifac.comun.entidades.LineaDetalle;
import sifac.comun.entidades.Moneda;
import sifac.comun.entidades.Producto;
import sifac.comun.entidades.TipoCambio;
import sifac.comun.logica.ServicioTipoCambio;
import sifac.pruebas.ServidorPrueba;

public class TipoCambioBccrTest {
    private static final String RESPUESTA_FICTICIA = """
            {"series": [{"valorDatoPorPeriodo": 500.00, "fecha": "2026-12-15"}],
             "nombreIndicador": "Tipo cambio venta",
             "codigoIndicador": "318"}
            """;

    @Rule
    public TemporaryFolder temporal = new TemporaryFolder();

    @Test(timeout = 12000)
    public void usaRespuestaValidaYRecuperaCotizacionPersistidaTrasUnaCaida() throws Exception {
        RepositorioTipoCambioBccr remoto;
        TipoCambio vigente;
        CacheTipoCambio cache = cache();
        try (ServidorPrueba servidor = new ServidorPrueba(0, escucha -> {
            try (Socket cliente = escucha.accept()) {
                responder(cliente, RESPUESTA_FICTICIA);
            }
        })) {
            remoto = repositorio(servidor, 1500);
            vigente = new ServicioTipoCambio(remoto, cache, mensaje -> {}).consultar();
            assertFalse(vigente.esAlmacenado());
            assertEquals(new BigDecimal("500.00"), vigente.getColonesPorDolar());
            assertEquals(LocalDate.of(2026, 12, 15), vigente.getFechaIndicador());
        }
        TipoCambio almacenado = new ServicioTipoCambio(remoto, cache, mensaje -> {}).consultar();
        assertTrue(almacenado.esAlmacenado());
        assertEquals(vigente.getFechaConsulta(), almacenado.getFechaConsulta());
        assertEquals(vigente.getColonesPorDolar(), almacenado.getColonesPorDolar());
        Documento factura = factura();
        factura.seleccionarMoneda(Moneda.USD, almacenado.getColonesPorDolar());
        assertEquals(new BigDecimal("9.04"), factura.calcularTotal());
        assertEquals(new BigDecimal("4520.00"), factura.calcularTotalColones());
        System.out.println("BCCR simulado | JSON válido, caché persistida tras caída y factura USD 9.04");
    }

    @Test(timeout = 12000)
    public void jsonInvalidoYNuloConservanLaUltimaCotizacionYElTiempoDeConsulta() throws Exception {
        CacheTipoCambio cache = cache();
        TipoCambio guardado = RepositorioTipoCambioBccr.interpretar(RESPUESTA_FICTICIA);
        cache.guardar(guardado);
        try (ServidorPrueba servidor = new ServidorPrueba(0, escucha -> {
            try (Socket cliente = escucha.accept()) {
                responder(cliente, RESPUESTA_FICTICIA.replace("500.00", "null"));
            }
        })) {
            TipoCambio obtenido = new ServicioTipoCambio(repositorio(servidor, 1500), cache, aviso -> {})
                    .consultar();
            assertTrue(obtenido.esAlmacenado());
            assertEquals(guardado.getFechaConsulta(), obtenido.getFechaConsulta());
            assertEquals(new BigDecimal("500.00"), cache.leer().getColonesPorDolar());
        }
        assertThrows(IOException.class, () -> RepositorioTipoCambioBccr.interpretar(
                RESPUESTA_FICTICIA.replace("\"318\"", "\"317\"")));
        assertThrows(IOException.class, () -> RepositorioTipoCambioBccr.interpretar(
                RESPUESTA_FICTICIA.replace("500.00", "-3")));
        assertThrows(IOException.class, () -> RepositorioTipoCambioBccr.interpretar(
                RESPUESTA_FICTICIA.replace("\"codigoIndicador\"", ",\"codigoIndicador\"")));
        assertThrows(IOException.class, () -> RepositorioTipoCambioBccr.interpretar("<html>Error</html>"));
    }

    @Test(timeout = 10000)
    public void tiempoDeEsperaSinCachePermiteSeguirConColonesYCierraLaConexion() throws Exception {
        try (ServidorPrueba servidor = new ServidorPrueba(0, escucha -> {
            try (Socket cliente = escucha.accept();
                 BufferedReader entrada = leerSolicitud(cliente)) {
                assertEquals(-1, entrada.read());
            }
        })) {
            ServicioTipoCambio servicio = new ServicioTipoCambio(repositorio(servidor, 300),
                    cache(), aviso -> {});
            IOException error = assertThrows(IOException.class, servicio::consultar);
            assertTrue(error.getMessage().contains("continuar facturando en colones"));
            assertEquals(new BigDecimal("4520.00"), factura().calcularTotal());
            assertNull(cache().leer());
            System.out.println("BCCR simulado | Espera agotada sin caché, CRC disponible y socket cerrado");
        }
    }

    private CacheTipoCambio cache() {
        return new CacheTipoCambio(temporal.getRoot().toPath().resolve("tasa.txt"));
    }

    private static RepositorioTipoCambioBccr repositorio(ServidorPrueba servidor, int espera) throws IOException {
        return new RepositorioTipoCambioBccr(
                URI.create("http://127.0.0.1:" + servidor.getPuerto() + "/indicador/318").toURL(), espera, null);
    }

    private static Documento factura() {
        Documento factura = new FacturaContado(new Cliente("112340567", "Cliente de prueba"), new BigDecimal("13"));
        factura.agregarLinea(new LineaDetalle(new Producto("P001", "Martillo", new BigDecimal("4000")), 1));
        return factura;
    }

    private static BufferedReader leerSolicitud(Socket cliente) throws IOException {
        cliente.setSoTimeout(3000);
        BufferedReader entrada = new BufferedReader(new InputStreamReader(cliente.getInputStream(),
                StandardCharsets.UTF_8));
        String linea;
        while ((linea = entrada.readLine()) != null && !linea.isBlank()) {
            // Se consumen los encabezados de la consulta HTTP.
        }
        return entrada;
    }

    private static void responder(Socket cliente, String cuerpo) throws IOException {
        try (BufferedReader entrada = leerSolicitud(cliente)) {
            byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
            String encabezados = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                    + datos.length + "\r\nConnection: close\r\n\r\n";
            cliente.getOutputStream().write(encabezados.getBytes(StandardCharsets.UTF_8));
            cliente.getOutputStream().write(datos);
            cliente.getOutputStream().flush();
        }
    }
}
