package com.pedidos360.usuarios.graph;

public class GraphNoConfiguradoException extends RuntimeException {
    public GraphNoConfiguradoException() {
        super("La integración con Microsoft Entra ID no está configurada en este entorno");
    }
}
