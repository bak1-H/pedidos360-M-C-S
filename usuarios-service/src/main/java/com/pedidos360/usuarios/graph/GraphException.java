package com.pedidos360.usuarios.graph;

public class GraphException extends RuntimeException {

    private final int status;
    private final boolean duplicado;
    private final boolean referenciaPendiente;

    public GraphException(int status, String mensaje) {
        this(status, mensaje, false);
    }

    public GraphException(int status, String mensaje, boolean duplicado) {
        this(status, mensaje, duplicado, false);
    }

    public GraphException(int status, String mensaje, boolean duplicado, boolean referenciaPendiente) {
        super(mensaje);
        this.status = status;
        this.duplicado = duplicado;
        this.referenciaPendiente = referenciaPendiente;
    }

    public GraphException(String mensaje, Throwable causa) {
        super(mensaje, causa);
        this.status = 0;
        this.duplicado = false;
        this.referenciaPendiente = false;
    }

    public int getStatus() {
        return status;
    }

    public boolean esDuplicado() {
        return duplicado;
    }

    public boolean esReplicacionPendiente() {
        return status == 404 || referenciaPendiente;
    }

    public boolean esRechazoDefinitivo() {
        return status >= 400 && status < 500;
    }
}
