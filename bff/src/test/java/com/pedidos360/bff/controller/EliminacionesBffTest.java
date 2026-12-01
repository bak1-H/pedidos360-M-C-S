package com.pedidos360.bff.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pedidos360.bff.client.EnviosClient;
import com.pedidos360.bff.client.NotificacionesClient;
import com.pedidos360.bff.client.PedidosClient;
import com.pedidos360.bff.client.UsuariosClient;
import com.pedidos360.bff.dto.CrearPedidoRequest;
import com.pedidos360.bff.dto.DetallePedidoDto;
import com.pedidos360.bff.dto.EnvioResponseDto;
import com.pedidos360.bff.dto.PaqueteDto;
import com.pedidos360.bff.dto.PedidoResponseDto;
import com.pedidos360.bff.exception.ConflictoException;
import com.pedidos360.bff.exception.EnvioRechazoException;
import com.pedidos360.bff.exception.NotificacionesRechazoException;
import com.pedidos360.bff.exception.RecursoNoEncontradoException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class EliminacionesBffTest {

    private static final String AUTORIZACION = "Bearer token-falso";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private PedidosClient pedidosClient;

    @MockitoBean
    private EnviosClient enviosClient;

    @MockitoBean
    private UsuariosClient usuariosClient;

    @MockitoBean
    private NotificacionesClient notificacionesClient;

    private void autenticarComo(String rol) {
        when(jwtDecoder.decode(anyString())).thenReturn(Jwt.withTokenValue("token-falso")
                .header("alg", "RS256")
                .subject("oid-1")
                .claim("oid", "oid-1")
                .claim("roles", List.of(rol))
                .audience(List.of("api://pedidos360-bff-test"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build());
    }

    private String pedidoJson() throws Exception {
        return objectMapper.writeValueAsString(new CrearPedidoRequest(
                "Origen 123",
                "Destino 456",
                "Ana Perez",
                "+56912345678",
                null,
                List.of(new DetallePedidoDto("Item", 1, BigDecimal.TEN)),
                new PaqueteDto(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, "CAJA"), null, null, null, null));
    }

    @Test
    @DisplayName("DELETE /bff/pedidos/{id} como ADMIN devuelve 204")
    void adminEliminaPedido() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/bff/pedidos/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNoContent());

        verify(pedidosClient).eliminar(eq(id), any());
    }

    @Test
    @DisplayName("DELETE /bff/pedidos/{id} con un envio asociado devuelve 409 y no elimina el pedido")
    void pedidoConEnvioNoSeElimina() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        when(enviosClient.buscarPorPedido(eq(id), any())).thenReturn(Optional.of(new EnvioResponseDto(
                UUID.randomUUID(), id, UUID.randomUUID(), "PENDIENTE", null, null, List.of())));

        mockMvc.perform(delete("/bff/pedidos/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO"));

        verify(pedidosClient, never()).eliminar(any(), any());
    }

    @Test
    @DisplayName("DELETE /bff/pedidos/{id} como CLIENTE devuelve 403 y no llama al servicio")
    void clienteNoEliminaPedido() throws Exception {
        autenticarComo("CLIENTE");

        mockMvc.perform(delete("/bff/pedidos/{id}", UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isForbidden());

        verifyNoInteractions(pedidosClient);
    }

    @Test
    @DisplayName("DELETE /bff/pedidos/{id} con pedido despachado devuelve 409")
    void eliminarPedidoEnConflictoDevuelve409() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        doThrow(new ConflictoException("Solo se puede eliminar un pedido en estado CREADO o CANCELADO"))
                .when(pedidosClient).eliminar(eq(id), any());

        mockMvc.perform(delete("/bff/pedidos/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO"));
    }

    @Test
    @DisplayName("DELETE /bff/pedidos/{id} inexistente devuelve 404")
    void eliminarPedidoInexistenteDevuelve404() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        doThrow(new RecursoNoEncontradoException("Pedido no encontrado: " + id))
                .when(pedidosClient).eliminar(eq(id), any());

        mockMvc.perform(delete("/bff/pedidos/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PUT /bff/pedidos/{id} como ADMIN actualiza el pedido")
    void adminActualizaPedido() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        when(pedidosClient.actualizar(eq(id), any(), any())).thenReturn(new PedidoResponseDto(
                id, UUID.randomUUID(), "CREADO", "Origen 123", "Destino 456", "Ana", "+56912345678", null, null, null, null, null, null, List.of(), null));

        mockMvc.perform(put("/bff/pedidos/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pedidoJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CREADO"));
    }

    @Test
    @DisplayName("PUT /bff/pedidos/{id} como CLIENTE devuelve 403")
    void clienteNoActualizaPedido() throws Exception {
        autenticarComo("CLIENTE");

        mockMvc.perform(put("/bff/pedidos/{id}", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pedidoJson()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(pedidosClient);
    }

    @Test
    @DisplayName("PUT /bff/pedidos/{id} con cuerpo invalido devuelve 400")
    void actualizarPedidoInvalidoDevuelve400() throws Exception {
        autenticarComo("ADMIN");

        mockMvc.perform(put("/bff/pedidos/{id}", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(pedidosClient, never()).actualizar(any(), any(), any());
    }

    @Test
    @DisplayName("DELETE /bff/envios/{id} como ADMIN devuelve 204")
    void adminEliminaEnvio() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/bff/envios/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNoContent());

        verify(enviosClient).eliminar(eq(id), any());
    }

    @Test
    @DisplayName("DELETE /bff/envios/{id} como REPARTIDOR devuelve 403")
    void repartidorNoEliminaEnvio() throws Exception {
        autenticarComo("REPARTIDOR");

        mockMvc.perform(delete("/bff/envios/{id}", UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isForbidden());

        verifyNoInteractions(enviosClient);
    }

    @Test
    @DisplayName("DELETE /bff/envios/{id} en un estado no eliminable devuelve 409")
    void eliminarEnvioEnTransitoDevuelve409() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        doThrow(new EnvioRechazoException(409, "ENVIO_NO_ELIMINABLE", "Solo se puede eliminar un envío PENDIENTE o FALLIDO"))
                .when(enviosClient).eliminar(eq(id), any());

        mockMvc.perform(delete("/bff/envios/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ENVIO_NO_ELIMINABLE"));
    }

    @Test
    @DisplayName("DELETE /bff/usuarios/{id} como ADMIN devuelve 204")
    void adminEliminaUsuario() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        when(usuariosClient.resolverUsuarioInternoId(any())).thenReturn(UUID.randomUUID());

        mockMvc.perform(delete("/bff/usuarios/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNoContent());

        verify(usuariosClient).eliminar(eq(id), any());
    }

    @Test
    @DisplayName("DELETE /bff/usuarios/{id} sobre el propio usuario devuelve 409")
    void adminNoPuedeEliminarseASiMismo() throws Exception {
        autenticarComo("ADMIN");
        UUID propio = UUID.randomUUID();
        when(usuariosClient.resolverUsuarioInternoId(any())).thenReturn(propio);

        mockMvc.perform(delete("/bff/usuarios/{id}", propio).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO"));

        verify(usuariosClient, never()).eliminar(any(), any());
    }

    @Test
    @DisplayName("DELETE /bff/usuarios/{id} como CLIENTE devuelve 403")
    void clienteNoEliminaUsuario() throws Exception {
        autenticarComo("CLIENTE");

        mockMvc.perform(delete("/bff/usuarios/{id}", UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isForbidden());

        verify(usuariosClient, never()).eliminar(any(), any());
    }

    @Test
    @DisplayName("DELETE /bff/usuarios/{id} inexistente devuelve 404")
    void eliminarUsuarioInexistenteDevuelve404() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        when(usuariosClient.resolverUsuarioInternoId(any())).thenReturn(UUID.randomUUID());
        doThrow(new RecursoNoEncontradoException("Usuario no encontrado: " + id))
                .when(usuariosClient).eliminar(eq(id), any());

        mockMvc.perform(delete("/bff/usuarios/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DELETE /bff/notificaciones/{id} como ADMIN devuelve 204")
    void adminEliminaNotificacion() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/bff/notificaciones/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNoContent());

        verify(notificacionesClient).eliminar(id);
    }

    @Test
    @DisplayName("DELETE /bff/notificaciones/{id} como CLIENTE devuelve 403")
    void clienteNoEliminaNotificacion() throws Exception {
        autenticarComo("CLIENTE");

        mockMvc.perform(delete("/bff/notificaciones/{id}", UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isForbidden());

        verifyNoInteractions(notificacionesClient);
    }

    @Test
    @DisplayName("DELETE /bff/notificaciones/{id} inexistente devuelve 404")
    void eliminarNotificacionInexistenteDevuelve404() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        doThrow(new NotificacionesRechazoException(404, "Notificación no encontrada"))
                .when(notificacionesClient).eliminar(id);

        mockMvc.perform(delete("/bff/notificaciones/{id}", id).header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isNotFound());
    }
}
