package sifac.comun.datos;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class TextoSeguro {
    private TextoSeguro() {
    }

    static String codificar(String texto) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    static String leer(String campo) {
        String texto = new String(Base64.getUrlDecoder().decode(campo), StandardCharsets.UTF_8);
        if (texto.isBlank() || texto.length() > 512 || texto.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Texto inválido");
        }
        return texto;
    }
}
