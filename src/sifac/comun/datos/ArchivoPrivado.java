package sifac.comun.datos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;

final class ArchivoPrivado {
    static final FileAttribute<Set<PosixFilePermission>> PERMISOS_ARCHIVO =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
    private static final FileAttribute<Set<PosixFilePermission>> PERMISOS_CARPETA =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));

    private ArchivoPrivado() {
    }

    static Path preparar(Path archivo) throws IOException {
        Path ruta = archivo.toAbsolutePath();
        Files.createDirectories(ruta.getParent(), PERMISOS_CARPETA);
        return ruta;
    }

    static List<String> leer(Path archivo) throws IOException {
        try {
            return Files.readAllLines(archivo, StandardCharsets.UTF_8);
        } catch (java.nio.file.NoSuchFileException excepcion) {
            return List.of();
        }
    }

    static void guardar(Path archivo, List<String> lineas) throws IOException {
        Path ruta = preparar(archivo);
        Path temporal = Files.createTempFile(ruta.getParent(), "sifac-", ".tmp", PERMISOS_ARCHIVO);
        try {
            Files.write(temporal, lineas, StandardCharsets.UTF_8);
            Files.move(temporal, ruta, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporal);
        }
    }
}
