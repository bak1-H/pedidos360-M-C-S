package com.pedidos360.usuarios.exception;

public class UsuarioNoEliminableException extends RuntimeException {
    public UsuarioNoEliminableException(String mensaje) {
        super(mensaje);
    }
}
