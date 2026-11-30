package com.pedidos360.bff.controller;

import com.pedidos360.bff.client.KafkaAdminClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class KafkaAdminBffControllerTest {

    private static final String AUTORIZACION = "Bearer token-falso";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private KafkaAdminClient kafkaAdminClient;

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
    @DisplayName("GET mensajes como ADMIN reenvia el limite y devuelve el contenido")
    void adminLeeMensajesConLimite() throws Exception {
        autenticarComo("ADMIN");
        when(kafkaAdminClient.consultar("/internal/kafka-admin/topicos/{nombre}/mensajes?limite={limite}", "t.uno", 50))
                .thenReturn(List.of(Map.of("offset", 7)));

        mockMvc.perform(get("/bff/kafka-admin/topicos/t.uno/mensajes?limite=50")
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].offset").value(7));
    }

    @Test
    @DisplayName("GET mensajes con particion la reenvia al servicio")
    void adminLeeMensajesDeUnaParticion() throws Exception {
        autenticarComo("ADMIN");

        mockMvc.perform(get("/bff/kafka-admin/topicos/t.uno/mensajes?particion=2")
                        .header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isOk());

        verify(kafkaAdminClient).consultar(
                "/internal/kafka-admin/topicos/{nombre}/mensajes?limite={limite}&particion={particion}", "t.uno", 20, 2);
    }

    @Test
    @DisplayName("GET mensajes como CLIENTE devuelve 403")
    void clienteNoLeeMensajes() throws Exception {
        autenticarComo("CLIENTE");

        mockMvc.perform(get("/bff/kafka-admin/topicos/t.uno/mensajes").header(HttpHeaders.AUTHORIZATION, AUTORIZACION))
                .andExpect(status().isForbidden());

        verifyNoInteractions(kafkaAdminClient);
    }
}
