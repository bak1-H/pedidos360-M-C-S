package com.pedidos360.envios.exception;

import com.pedidos360.envios.model.EstadoEnvio;

public class EnvioNoEliminableException extends RuntimeException {

    public EnvioNoEliminableException(EstadoEnvio actual) {
        super("Solo se puede eliminar un envío PENDIENTE o FALLIDO, estado actual: " + actual);
    }
}
