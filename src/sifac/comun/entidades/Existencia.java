package sifac.comun.entidades;

import java.util.Objects;

public class Existencia {
    private final Producto producto;
    private final int cantidad;

    public Existencia(Producto producto, int cantidad) {
        this.producto = Objects.requireNonNull(producto);
        if (cantidad < 0) {
            throw new IllegalArgumentException("Existencia negativa");
        }
        this.cantidad = cantidad;
    }

    public Producto getProducto() {
        return producto;
    }

    public int getCantidad() {
        return cantidad;
    }
}
