package sifac.comun.datos;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import sifac.comun.entidades.Cliente;

public class RepositorioClientesConCache implements RepositorioClientes {
    private final RepositorioClientes origen;
    private final Path archivo;
    private final Consumer<String> avisar;
    private final Map<String, Cliente> clientes = new TreeMap<>();

    public RepositorioClientesConCache(RepositorioClientes origen, Path archivo, Consumer<String> avisar) {
        this.origen = origen;
        this.archivo = archivo;
        this.avisar = avisar;
        try {
            for (String linea : ArchivoPrivado.leer(archivo)) {
                String[] campos = linea.split("\\|", -1);
                if (campos.length != 2 || !campos[0].matches("[0-9]{9}")) {
                    throw new IOException("Entrada de padrón almacenada inválida");
                }
                clientes.put(campos[0], new Cliente(campos[0], TextoSeguro.leer(campos[1])));
            }
        } catch (IOException | IllegalArgumentException excepcion) {
            avisar.accept("No se pudieron cargar todos los clientes almacenados.");
        }
    }

    @Override
    public synchronized Cliente buscarPorCedula(String cedula) {
        if (cedula == null || !cedula.matches("[0-9]{9}")) {
            throw new IllegalArgumentException("La cédula debe contener nueve dígitos");
        }
        Cliente cliente;
        try {
            cliente = origen.buscarPorCedula(cedula);
        } catch (ServicioPadronException excepcion) {
            Cliente archivado = clientes.get(cedula);
            if (archivado == null) {
                throw new ServicioPadronException(
                        "Padrón no disponible. La cédula no está almacenada y no se puede verificar.", excepcion);
            }
            avisar.accept("Padrón no disponible. Se usan los datos almacenados de este cliente.");
            return archivado;
        }
        Cliente anterior = cliente == null ? clientes.remove(cedula) : clientes.put(cedula, cliente);
        if (cliente == null ? anterior != null
                : anterior == null || !cliente.getNombre().equals(anterior.getNombre())) {
            guardar();
        }
        return cliente;
    }

    private void guardar() {
        List<String> lineas = new ArrayList<>();
        for (Cliente cliente : clientes.values()) {
            lineas.add(cliente.getCedula() + "|" + TextoSeguro.codificar(cliente.getNombre()));
        }
        try {
            ArchivoPrivado.guardar(archivo, lineas);
        } catch (IOException excepcion) {
            avisar.accept("La actualización de la caché del padrón quedó solo en memoria.");
        }
    }
}
