package com.pedidos360.usuarios.exception;

import com.pedidos360.usuarios.graph.GraphException;
import com.pedidos360.usuarios.graph.GraphNoConfiguradoException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void graphNoConfiguradoSeTraduceA503ConMensajeEnEspanol() {
        var respuesta = handler.graphNoConfigurado(new GraphNoConfiguradoException());

        assertThat(respuesta.getStatusCode().value()).isEqualTo(503);
        assertThat(respuesta.getBody().codigo()).isEqualTo("GRAPH_NO_CONFIGURADO");
        assertThat(respuesta.getBody().mensaje()).contains("no está configurada");
    }

    @Test
    void unFalloDeGraphSeTraduceA502() {
        var respuesta = handler.graphFallo(new GraphException(403, "rechazado"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(502);
        assertThat(respuesta.getBody().codigo()).isEqualTo("GRAPH_ERROR");
    }

    @Test
    void unUsuarioNoModificableSeTraduceA409() {
        var respuesta = handler.noModificable(new UsuarioNoModificableException("no"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(respuesta.getBody().codigo()).isEqualTo("USUARIO_NO_MODIFICABLE");
    }

    @Test
    void unUsuarioNoEliminableSeTraduceA409() {
        var respuesta = handler.noEliminable(new UsuarioNoEliminableException("no"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(409);
        assertThat(respuesta.getBody().codigo()).isEqualTo("USUARIO_NO_ELIMINABLE");
    }
}
