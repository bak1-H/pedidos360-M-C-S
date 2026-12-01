package com.pedidos360.bff.client;

import com.pedidos360.bff.dto.CrearPedidoRequest;
import com.pedidos360.bff.dto.DetallePedidoDto;
import com.pedidos360.bff.dto.PaqueteDto;
import com.pedidos360.bff.exception.ConflictoException;
import com.pedidos360.bff.exception.RecursoNoEncontradoException;
import com.pedidos360.bff.security.IdentidadInterna;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PedidosClientTest {

    private final IdentidadInterna identidad = new IdentidadInterna("oid-1", List.of("ADMIN"));

    private final CrearPedidoRequest request = new CrearPedidoRequest(
            "Origen",
            "Destino",
            "Ana Perez",
            "+56912345678",
            null,
            List.of(new DetallePedidoDto("Item", 1, BigDecimal.TEN)),
            new PaqueteDto(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, "CAJA"), null, null, null, null);

    private PedidosClient clienteQueResponde(HttpStatus status, String cuerpo) {
        WebClient webClient = WebClient.builder()
                .exchangeFunction(solicitud -> Mono.just(ClientResponse.create(status)
                        .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .body(cuerpo)
                        .build()))
                .build();
        return new PedidosClient(webClient);
    }

    @Test
    void eliminarConUn204NoLanzaNada() {
        clienteQueResponde(HttpStatus.NO_CONTENT, "").eliminar(UUID.randomUUID(), identidad);
    }

    @Test
    void eliminarTraduceUn404EnRecursoNoEncontrado() {
        PedidosClient client = clienteQueResponde(HttpStatus.NOT_FOUND, "{}");

        assertThatThrownBy(() -> client.eliminar(UUID.randomUUID(), identidad))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void eliminarTraduceUn409EnConflicto() {
        PedidosClient client = clienteQueResponde(HttpStatus.CONFLICT, "{}");

        assertThatThrownBy(() -> client.eliminar(UUID.randomUUID(), identidad))
                .isInstanceOf(ConflictoException.class)
                .hasMessageContaining("CREADO o CANCELADO");
    }

    @Test
    void actualizarDevuelveElPedidoActualizado() {
        UUID id = UUID.randomUUID();
        PedidosClient client = clienteQueResponde(HttpStatus.OK,
                "{\"id\":\"" + id + "\",\"estado\":\"CREADO\",\"direccionOrigen\":\"Origen\"}");

        assertThat(client.actualizar(id, request, identidad).direccionOrigen()).isEqualTo("Origen");
    }

    @Test
    void actualizarTraduceUn409EnConflicto() {
        PedidosClient client = clienteQueResponde(HttpStatus.CONFLICT, "{}");

        assertThatThrownBy(() -> client.actualizar(UUID.randomUUID(), request, identidad))
                .isInstanceOf(ConflictoException.class);
    }

    @Test
    void actualizarTraduceUn404EnRecursoNoEncontrado() {
        PedidosClient client = clienteQueResponde(HttpStatus.NOT_FOUND, "{}");

        assertThatThrownBy(() -> client.actualizar(UUID.randomUUID(), request, identidad))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }
}
