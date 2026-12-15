package sifac.comun.entidades;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import sifac.comun.estructuras.ListaEnlazada;
import sifac.comun.estructuras.Pila;

public abstract class Documento {
    private final Cliente cliente;
    private final BigDecimal porcentajeImpuesto;
    private final Pila<LineaDetalle> lineas = new Pila<>();
    private final ListaEnlazada<EstadoDocumento> historial = new ListaEnlazada<>();
    private EstadoDocumento estado;
    private long numero;
    private LocalDate fechaEmision;
    private Moneda moneda = Moneda.CRC;
    private BigDecimal tipoCambio = BigDecimal.ONE;

    protected Documento(Cliente cliente, BigDecimal porcentajeImpuesto) {
        if (cliente == null) {
            throw new IllegalArgumentException("Indique el cliente del documento");
        }
        if (porcentajeImpuesto == null || porcentajeImpuesto.signum() < 0) {
            throw new IllegalArgumentException("El porcentaje de impuesto debe ser mayor o igual a cero");
        }
        this.cliente = cliente;
        this.porcentajeImpuesto = porcentajeImpuesto;
        cambiarEstado(EstadoDocumento.BORRADOR);
    }

    public Cliente getCliente() {
        return cliente;
    }

    public synchronized long getNumero() {
        return numero;
    }

    public synchronized LocalDate getFechaEmision() {
        return fechaEmision;
    }

    public synchronized EstadoDocumento getEstado() {
        return estado;
    }

    public synchronized EstadoDocumento[] getHistorial() {
        EstadoDocumento[] copia = new EstadoDocumento[historial.cantidad()];
        historial.copiarEn(copia);
        return copia;
    }

    public synchronized LineaDetalle[] getLineas() {
        LineaDetalle[] copia = new LineaDetalle[lineas.cantidad()];
        lineas.copiarEnOrdenDeInsercion(copia);
        return copia;
    }

    public String getTipo() {
        return getTipoDocumento().toString();
    }

    public abstract TipoDocumento getTipoDocumento();

    public abstract BigDecimal calcularTotal();

    public abstract boolean descuentaInventario();

    public BigDecimal getPorcentajeImpuesto() {
        return porcentajeImpuesto;
    }

    public synchronized Moneda getMoneda() {
        return moneda;
    }

    public synchronized BigDecimal getTipoCambio() {
        return tipoCambio;
    }

    public synchronized void seleccionarMoneda(Moneda moneda, BigDecimal tipoCambio) {
        exigirBorrador();
        if (moneda == null || tipoCambio == null || tipoCambio.signum() <= 0
                || (moneda == Moneda.CRC && tipoCambio.compareTo(BigDecimal.ONE) != 0)) {
            throw new IllegalArgumentException("Moneda o tipo de cambio inválido");
        }
        this.moneda = moneda;
        this.tipoCambio = tipoCambio;
    }

    public synchronized void agregarLinea(LineaDetalle linea) {
        exigirBorrador();
        if (linea == null) {
            throw new IllegalArgumentException("Indique la línea de detalle");
        }
        lineas.apilar(linea);
    }

    public synchronized LineaDetalle deshacerLinea() {
        exigirBorrador();
        if (lineas.estaVacia()) {
            throw new IllegalStateException("El documento no tiene líneas para deshacer");
        }
        return lineas.desapilar();
    }

    public synchronized void validarEmision() {
        exigirBorrador();
        if (lineas.estaVacia()) {
            throw new IllegalStateException("Agregue al menos una línea antes de emitir");
        }
    }

    public synchronized void registrarEmision(long numero, LocalDate fechaEmision) {
        validarEmision();
        if (numero <= 0 || fechaEmision == null) {
            throw new IllegalArgumentException("Indique el consecutivo y la fecha de emisión");
        }
        this.numero = numero;
        this.fechaEmision = fechaEmision;
        cambiarEstado(EstadoDocumento.EMITIDO);
    }

    public synchronized void registrarPendiente(LocalDate fecha) {
        validarEmision();
        if (fecha == null) {
            throw new IllegalArgumentException("Indique la fecha de emisión");
        }
        fechaEmision = fecha;
        cambiarEstado(EstadoDocumento.EMITIDO);
    }

    public synchronized void confirmarEnvio(long consecutivo, LocalDate fecha) {
        if (estado != EstadoDocumento.EMITIDO || numero != 0 || consecutivo <= 0 || fecha == null) {
            throw new IllegalStateException("Confirmación incompatible con el documento pendiente");
        }
        numero = consecutivo;
        fechaEmision = fecha;
        marcarEnviado();
    }

    public synchronized void rechazarEnvio() {
        if (estado != EstadoDocumento.EMITIDO || numero != 0) {
            throw new IllegalStateException("El documento no está pendiente de confirmación");
        }
        cambiarEstado(EstadoDocumento.RECHAZADO);
    }

    public synchronized void marcarEnviado() {
        if (numero <= 0) {
            throw new IllegalStateException("El documento requiere un consecutivo para marcarse enviado");
        }
        if (estado == EstadoDocumento.EMITIDO) {
            cambiarEstado(EstadoDocumento.ENVIADO);
        }
    }

    protected synchronized BigDecimal calcularTotalConImpuesto() {
        return convertir(totalBase());
    }

    public synchronized BigDecimal calcularSubtotal() {
        return convertir(subtotalBase());
    }

    public synchronized BigDecimal calcularImpuesto() {
        return calcularTotal().subtract(calcularSubtotal());
    }

    public synchronized BigDecimal calcularTotalColones() {
        return totalBase().setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal convertir(BigDecimal monto) {
        return monto.divide(tipoCambio, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal totalBase() {
        BigDecimal subtotal = subtotalBase();
        BigDecimal impuesto = subtotal.multiply(porcentajeImpuesto.movePointLeft(2));
        return subtotal.add(impuesto);
    }

    private BigDecimal subtotalBase() {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (LineaDetalle linea : getLineas()) {
            subtotal = subtotal.add(linea.calcularSubtotal());
        }
        return subtotal.multiply(BigDecimal.valueOf(signoMontos()));
    }

    protected int signoMontos() {
        return 1;
    }

    private void exigirBorrador() {
        if (estado != EstadoDocumento.BORRADOR) {
            throw new IllegalStateException("El documento ya fue emitido");
        }
    }

    private void cambiarEstado(EstadoDocumento nuevoEstado) {
        estado = nuevoEstado;
        historial.agregar(nuevoEstado);
    }
}
