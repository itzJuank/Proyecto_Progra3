package sifac.comun.datos;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class DiarioDocumentos implements AutoCloseable {
    private final Path archivo;
    private final FileChannel canal;
    private List<String> eventos;

    public DiarioDocumentos(Path archivo) throws IOException {
        this.archivo = ArchivoPrivado.preparar(archivo);
        Path rutaBloqueo = this.archivo.resolveSibling(this.archivo.getFileName() + ".lock");
        canal = FileChannel.open(rutaBloqueo,
                Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE),
                ArchivoPrivado.PERMISOS_ARCHIVO);
        try {
            if (canal.tryLock() == null) {
                throw new IOException("Estos datos ya están abiertos por otra instancia");
            }
            eventos = ArchivoPrivado.leer(this.archivo);
        } catch (OverlappingFileLockException excepcion) {
            canal.close();
            throw new IOException("Estos datos ya están abiertos por otra instancia", excepcion);
        } catch (IOException | RuntimeException excepcion) {
            canal.close();
            throw excepcion;
        }
    }

    public synchronized List<String> leer() {
        return new ArrayList<>(eventos);
    }

    public synchronized void agregar(String evento) throws IOException {
        List<String> copia = new ArrayList<>(eventos);
        copia.add(evento);
        ArchivoPrivado.guardar(archivo, copia);
        eventos = copia;
    }

    @Override
    public void close() throws IOException {
        canal.close();
    }
}
