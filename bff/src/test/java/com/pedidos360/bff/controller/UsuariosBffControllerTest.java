package com.pedidos360.bff.controller;

import com.pedidos360.bff.client.UsuariosClient;
import com.pedidos360.bff.dto.UsuarioCreadoDto;
import com.pedidos360.bff.dto.UsuarioDto;
import com.pedidos360.bff.exception.UsuariosRechazoException;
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

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UsuariosBffControllerTest {

    private static final String AUTORIZACION = "Bearer token-falso";
    private static final String CUERPO_VALIDO = "{\"nombre\":\"Ana Soto\",\"alias\":\"ana.soto\",\"rol\":\"REPARTIDOR\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private UsuariosClient usuariosClient;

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

    @Test
    @DisplayName("POST /bff/usuarios como ADMIN devuelve 201 con la password temporal")
    void adminCreaUsuario() throws Exception {
        autenticarComo("ADMIN");
        when(usuariosClient.crearEnEntra(any(), any())).thenReturn(new UsuarioCreadoDto(
                UUID.randomUUID(), "oid-9", "Ana Soto", "ana.soto@dominio.test", "REPARTIDOR", null, true, "Temporal-123"));

        mockMvc.perform(post("/bff/usuarios")
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUERPO_VALIDO))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.passwordTemporal").value("Temporal-123"))
                .andExpect(jsonPath("$.creadoPorApp").value(true));
    }

    @Test
    @DisplayName("POST /bff/usuarios como CLIENTE o REPARTIDOR devuelve 403")
    void otrosRolesNoCreanUsuarios() throws Exception {
        for (String rol : List.of("CLIENTE", "REPARTIDOR")) {
            autenticarComo(rol);
            mockMvc.perform(post("/bff/usuarios")
                            .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(CUERPO_VALIDO))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(usuariosClient);
    }

    @Test
    @DisplayName("POST /bff/usuarios con alias o rol invalidos devuelve 400")
    void crearConDatosInvalidosDevuelve400() throws Exception {
        autenticarComo("ADMIN");

        mockMvc.perform(post("/bff/usuarios")
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"alias\":\"con espacio@\",\"rol\":\"DUENO\"}"))
                .andExpect(status().isBadRequest());

        verify(usuariosClient, never()).crearEnEntra(any(), any());
    }

    @Test
    @DisplayName("POST /bff/usuarios con alias que termina en punto o guion devuelve 400")
    void crearConAliasQueTerminaEnSimboloDevuelve400() throws Exception {
        autenticarComo("ADMIN");

        for (String alias : List.of("ana.", "ana-")) {
            mockMvc.perform(post("/bff/usuarios")
                            .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nombre\":\"Ana\",\"alias\":\"" + alias + "\",\"rol\":\"CLIENTE\"}"))
                    .andExpect(status().isBadRequest());
        }

        verify(usuariosClient, never()).crearEnEntra(any(), any());
    }

    @Test
    @DisplayName("POST /bff/usuarios propaga el 409 del servicio de usuarios")
    void crearDuplicadoDevuelve409() throws Exception {
        autenticarComo("ADMIN");
        when(usuariosClient.crearEnEntra(any(), any()))
                .thenThrow(new UsuariosRechazoException(409, "USUARIO_DUPLICADO", "Ya existe un usuario"));

        mockMvc.perform(post("/bff/usuarios")
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUERPO_VALIDO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("USUARIO_DUPLICADO"));
    }

    @Test
    @DisplayName("POST /bff/usuarios propaga el 503 cuando Graph no esta configurado")
    void crearSinGraphDevuelve503() throws Exception {
        autenticarComo("ADMIN");
        when(usuariosClient.crearEnEntra(any(), any()))
                .thenThrow(new UsuariosRechazoException(503, "GRAPH_NO_CONFIGURADO", "La integración no está configurada"));

        mockMvc.perform(post("/bff/usuarios")
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CUERPO_VALIDO))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("GRAPH_NO_CONFIGURADO"));
    }

    @Test
    @DisplayName("PATCH /bff/usuarios/{id}/rol como ADMIN cambia el rol")
    void adminCambiaRol() throws Exception {
        autenticarComo("ADMIN");
        UUID id = UUID.randomUUID();
        when(usuariosClient.resolverUsuarioInternoId(any())).thenReturn(UUID.randomUUID());
        when(usuariosClient.cambiarRolEnEntra(eq(id), eq("ADMIN"), any())).thenReturn(
                new UsuarioDto(id, "oid-2", "Luis", "luis@dominio.test", "ADMIN", null, true));

        mockMvc.perform(patch("/bff/usuarios/{id}/rol", id)
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rol").value("ADMIN"));
    }

    @Test
    @DisplayName("PATCH /bff/usuarios/{id}/rol sobre el propio usuario devuelve 409")
    void adminNoCambiaSuPropioRol() throws Exception {
        autenticarComo("ADMIN");
        UUID propio = UUID.randomUUID();
        when(usuariosClient.resolverUsuarioInternoId(any())).thenReturn(propio);

        mockMvc.perform(patch("/bff/usuarios/{id}/rol", propio)
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"CLIENTE\"}"))
                .andExpect(status().isConflict());

        verify(usuariosClient, never()).cambiarRolEnEntra(any(), any(), any());
    }

    @Test
    @DisplayName("PATCH /bff/usuarios/{id}/rol como CLIENTE devuelve 403")
    void clienteNoCambiaRoles() throws Exception {
        autenticarComo("CLIENTE");

        mockMvc.perform(patch("/bff/usuarios/{id}/rol", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(usuariosClient);
    }

    @Test
    @DisplayName("PATCH /bff/usuarios/{id}/rol con rol invalido devuelve 400")
    void cambiarRolInvalidoDevuelve400() throws Exception {
        autenticarComo("ADMIN");

        mockMvc.perform(patch("/bff/usuarios/{id}/rol", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"SUPERUSUARIO\"}"))
                .andExpect(status().isBadRequest());
    }
}
