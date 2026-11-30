package com.pedidos360.bff.client;

import com.pedidos360.bff.dto.CrearUsuarioEntraRequest;
import com.pedidos360.bff.exception.RecursoNoEncontradoException;
import com.pedidos360.bff.exception.UsuariosRechazoException;
import com.pedidos360.bff.security.IdentidadInterna;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UsuariosClientTest {

    private final IdentidadInterna identidad = new IdentidadInterna("oid-1", List.of("ADMIN"));
    private final CrearUsuarioEntraRequest solicitud = new CrearUsuarioEntraRequest("Ana", "ana", "ADMIN");

    private UsuariosClient clienteQueResponde(HttpStatus status, String cuerpo) {
        WebClient webClient = WebClient.builder()
                .exchangeFunction(request -> Mono.just(ClientResponse.create(status)
                        .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .body(cuerpo)
                        .build()))
                .build();
        return new UsuariosClient(webClient);
    }

    @Test
    void propagaElConflictoConSuCodigoYMensaje() {
        UsuariosClient client = clienteQueResponde(HttpStatus.CONFLICT,
                "{\"status\":409,\"codigo\":\"USUARIO_DUPLICADO\",\"mensaje\":\"Ya existe un usuario con el correo ana@x.cl\"}");

        assertThatThrownBy(() -> client.crearEnEntra(solicitud, identidad))
                .isInstanceOfSatisfying(UsuariosRechazoException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(409);
                    assertThat(ex.getCodigo()).isEqualTo("USUARIO_DUPLICADO");
                    assertThat(ex.getMessage()).contains("ana@x.cl");
                });
    }

    @Test
    void propagaElServicioNoDisponibleCuandoGraphNoEstaConfigurado() {
        UsuariosClient client = clienteQueResponde(HttpStatus.SERVICE_UNAVAILABLE,
                "{\"status\":503,\"codigo\":\"GRAPH_NO_CONFIGURADO\",\"mensaje\":\"no está configurada\"}");

        assertThatThrownBy(() -> client.eliminar(UUID.randomUUID(), identidad))
                .isInstanceOfSatisfying(UsuariosRechazoException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(503);
                    assertThat(ex.getCodigo()).isEqualTo("GRAPH_NO_CONFIGURADO");
                });
    }

    @Test
    void unUsuarioInexistenteSeTraduceANoEncontrado() {
        UsuariosClient client = clienteQueResponde(HttpStatus.NOT_FOUND,
                "{\"status\":404,\"codigo\":\"RECURSO_NO_ENCONTRADO\",\"mensaje\":\"no existe\"}");

        assertThatThrownBy(() -> client.cambiarRolEnEntra(UUID.randomUUID(), "ADMIN", identidad))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void unaRespuesta401DelServicioNoSeReenviaAlUsuario() {
        UsuariosClient client = clienteQueResponde(HttpStatus.UNAUTHORIZED, "{}");

        assertThatThrownBy(() -> client.eliminar(UUID.randomUUID(), identidad))
                .isInstanceOf(WebClientResponseException.class);
    }

    @Test
    void creaYDevuelveLaPasswordTemporal() {
        UsuariosClient client = clienteQueResponde(HttpStatus.CREATED,
                "{\"id\":\"" + UUID.randomUUID() + "\",\"azureAdObjectId\":\"oid-9\",\"nombre\":\"Ana\","
                        + "\"email\":\"ana@x.cl\",\"rol\":\"ADMIN\",\"creadoPorApp\":true,\"passwordTemporal\":\"Temporal-123\"}");

        assertThat(client.crearEnEntra(solicitud, identidad).passwordTemporal()).isEqualTo("Temporal-123");
    }
}
