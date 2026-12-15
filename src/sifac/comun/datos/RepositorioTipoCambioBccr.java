package sifac.comun.datos;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import sifac.comun.entidades.TipoCambio;

public class RepositorioTipoCambioBccr implements RepositorioTipoCambio {
    public static final String URL_VENTA = "https://www.bccr.fi.cr/content/bccr/cr/es/home/"
            + "jcr:content/root/container/container/economicindicators/"
            + "item_1774647976317.indicator.318.json";
    private static final int MAXIMO_BYTES = 32_768;
    private static final String NUMERO = "-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?";
    private static final Pattern CAMPO = Pattern.compile(
            "\\s*\"([a-zA-Z][a-zA-Z0-9_]*)\"\\s*:\\s*"
            + "(\"[^\"\\\\\\p{Cntrl}]*\"|" + NUMERO + "|null|\\[\\s*\\{[^{}\\[\\]]*}\\s*])\\s*(,|\\z)");

    private final URL url;
    private final int esperaMs;
    private final String token;

    public RepositorioTipoCambioBccr(URL url, int esperaMs, String token) {
        if (esperaMs <= 0 || (!url.getProtocol().equals("https") && !url.getProtocol().equals("http"))
                || (token != null && !token.isBlank() && !url.getProtocol().equals("https"))) {
            throw new IllegalArgumentException("Configuración del BCCR inválida");
        }
        this.url = url;
        this.esperaMs = esperaMs;
        this.token = token;
    }

    public static RepositorioTipoCambioBccr desdeEntorno() throws IOException {
        String direccion = System.getenv("SIFAC_BCCR_URL");
        URI uri = URI.create(direccion == null || direccion.isBlank() ? URL_VENTA : direccion);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Configure una URL HTTPS válida para el BCCR");
        }
        return new RepositorioTipoCambioBccr(uri.toURL(), 4000, System.getenv("SIFAC_BCCR_TOKEN"));
    }

    @Override
    public TipoCambio consultar() throws IOException {
        HttpURLConnection conexion = (HttpURLConnection) url.openConnection();
        conexion.setConnectTimeout(esperaMs);
        conexion.setReadTimeout(esperaMs);
        conexion.setInstanceFollowRedirects(false);
        conexion.setRequestProperty("Accept", "application/json");
        if (token != null && !token.isBlank()) {
            conexion.setRequestProperty("Authorization", "Bearer " + token);
        }
        try {
            int estado = conexion.getResponseCode();
            if (estado != HttpURLConnection.HTTP_OK) {
                try (InputStream error = conexion.getErrorStream()) {
                    throw new IOException("El BCCR respondió HTTP " + estado);
                }
            }
            try (InputStream entrada = conexion.getInputStream()) {
                String contenido = conexion.getContentType();
                if (contenido == null || !contenido.toLowerCase(Locale.ROOT).startsWith("application/json")) {
                    throw new IOException("El BCCR devolvió un formato inesperado");
                }
                byte[] datos = entrada.readNBytes(MAXIMO_BYTES + 1);
                if (datos.length > MAXIMO_BYTES) {
                    throw new IOException("Respuesta del BCCR demasiado extensa");
                }
                return interpretar(new String(datos, StandardCharsets.UTF_8));
            }
        } finally {
            conexion.disconnect();
        }
    }

    static TipoCambio interpretar(String respuesta) throws IOException {
        try {
            Map<String, String> campos = leerObjeto(respuesta);
            if (!"\"318\"".equals(campos.get("codigoIndicador"))) {
                throw new IllegalArgumentException("Se esperaba el indicador de venta 318");
            }
            String serie = campos.getOrDefault("series", "");
            if (!serie.startsWith("[") || !serie.endsWith("]")) {
                throw new IllegalArgumentException("Falta el dato diario de venta");
            }
            Map<String, String> dato = leerObjeto(serie.substring(1, serie.length() - 1));
            String fecha = dato.getOrDefault("fecha", "");
            String valor = dato.getOrDefault("valorDatoPorPeriodo", "");
            if (!fecha.matches("\"[0-9]{4}-[0-9]{2}-[0-9]{2}\"") || !valor.matches(NUMERO)) {
                throw new IllegalArgumentException("Fecha o tasa inválida");
            }
            return new TipoCambio(new BigDecimal(valor),
                    LocalDate.parse(fecha.substring(1, fecha.length() - 1)), Instant.now());
        } catch (IllegalArgumentException | DateTimeParseException excepcion) {
            throw new IOException("El BCCR no devolvió un tipo de cambio de venta válido", excepcion);
        }
    }

    private static Map<String, String> leerObjeto(String json) {
        String texto = json.strip();
        if (!texto.startsWith("{") || !texto.endsWith("}")) {
            throw new IllegalArgumentException("Objeto JSON inválido");
        }
        texto = texto.substring(1, texto.length() - 1);
        Map<String, String> campos = new HashMap<>();
        Matcher coincidencia = CAMPO.matcher(texto);
        int inicio = 0;
        String separador = "";
        while (coincidencia.find()) {
            if (coincidencia.start() != inicio || campos.putIfAbsent(coincidencia.group(1),
                    coincidencia.group(2)) != null) {
                throw new IllegalArgumentException("Campo JSON inválido");
            }
            inicio = coincidencia.end();
            separador = coincidencia.group(3);
        }
        if (inicio != texto.length() || !separador.isEmpty() || campos.isEmpty()) {
            throw new IllegalArgumentException("Objeto JSON incompleto");
        }
        return campos;
    }
}
