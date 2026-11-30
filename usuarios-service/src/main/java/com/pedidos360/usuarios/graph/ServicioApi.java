package com.pedidos360.usuarios.graph;

import java.util.Map;

public record ServicioApi(String id, Map<String, String> rolesPorValor) {

    public String rolId(String valor) {
        String rolId = rolesPorValor.get(valor);
        if (rolId == null) {
            throw new GraphException(502, "La aplicación pedidos360-api no define el rol " + valor);
        }
        return rolId;
    }
}
