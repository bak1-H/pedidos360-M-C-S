package com.pedidos360.usuarios.graph;

public class GraphException extends RuntimeException {

    private final int status;
    private final boolean duplicado;

    public GraphException(int status, String mensaje) {
        this(status, mensaje, false);
    }

    public GraphException(int status, String mensaje, boolean duplicado) {
        super(mensaje);
        this.status = status;
        this.duplicado = duplicado;
    }

    public GraphException(String mensaje, Throwable causa) {
        super(mensaje, causa);
        this.status = 0;
        this.duplicado = false;
    }

    public int getStatus() {
        return status;
    }

    public boolean esDuplicado() {
        return duplicado;
    }

    public boolean esRechazoDefinitivo() {
        return status >= 400 && status < 500;
    }
}
