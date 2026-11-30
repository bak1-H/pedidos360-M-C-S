package com.pedidos360.usuarios.exception;

public class UsuarioNoModificableException extends RuntimeException {
    public UsuarioNoModificableException(String mensaje) {
        super(mensaje);
    }
}
