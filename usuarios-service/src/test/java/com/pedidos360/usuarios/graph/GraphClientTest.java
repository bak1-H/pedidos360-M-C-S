package com.pedidos360.usuarios.graph;

import com.pedidos360.usuarios.exception.UsuarioDuplicadoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GraphClientTest {

    private static final String TOKEN_URL = "https://login.test/tenant-1/oauth2/v2.0/token";
    private static final String GRAPH = "https://graph.test/v1.0";
    private static final String TOKEN_OK = "{\"access_token\":\"token-1\",\"expires_in\":3600}";

    private final AtomicReference<Instant> ahora = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));

    private final Clock reloj = new Clock() {
        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora.get();
        }
    };

    private MockRestServiceServer servidor;
    private GraphClient cliente;

    @BeforeEach
    void preparar() {
        RestClient.Builder builder = RestClient.builder();
        servidor = MockRestServiceServer.bindTo(builder).build();
        GraphProperties propiedades = new GraphProperties(
                "tenant-1", "client-1", "secreto-de-prueba", "dominio.test", "api-1",
                "https://login.test", "https://graph.test", 0L);
        cliente = new GraphClient(builder, propiedades, reloj);
    }

    private void esperarToken() {
        servidor.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("grant_type=client_credentials")))
                .andExpect(content().string(containsString("scope=https%3A%2F%2Fgraph.microsoft.com%2F.default")))
                .andRespond(withSuccess(TOKEN_OK, MediaType.APPLICATION_JSON));
    }

    private void esperarBorradoDeUsuario(String id) {
        servidor.expect(requestTo(GRAPH + "/users/" + id))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("Authorization", "Bearer token-1"))
                .andRespond(withNoContent());
    }

    @Test
    void elTokenSeReutilizaHastaCercaDeSuExpiracionYLuegoSeRenueva() {
        esperarToken();
        esperarBorradoDeUsuario("a");
        esperarBorradoDeUsuario("b");
        esperarToken();
        esperarBorradoDeUsuario("c");

        cliente.eliminarUsuario("a");
        cliente.eliminarUsuario("b");
        ahora.set(ahora.get().plusSeconds(3600));
        cliente.eliminarUsuario("c");

        servidor.verify();
    }

    @Test
    void creaElUsuarioConPasswordTemporalYCambioObligatorio() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.accountEnabled").value(true))
                .andExpect(jsonPath("$.displayName").value("Ana Soto"))
                .andExpect(jsonPath("$.mailNickname").value("ana"))
                .andExpect(jsonPath("$.userPrincipalName").value("ana@dominio.test"))
                .andExpect(jsonPath("$.passwordProfile.forceChangePasswordNextSignIn").value(true))
                .andExpect(jsonPath("$.passwordProfile.password").value("Temporal-123"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"u-1\",\"userPrincipalName\":\"ana@dominio.test\"}"));

        UsuarioGraph creado = cliente.crearUsuario("Ana Soto", "ana", "Temporal-123");

        assertThat(creado.id()).isEqualTo("u-1");
        assertThat(creado.userPrincipalName()).isEqualTo("ana@dominio.test");
        servidor.verify();
    }

    @Test
    void unUpnDuplicadoEnGraphSeTraduceAConflicto() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"Request_BadRequest\",\"message\":\"Another object with the same value for property userPrincipalName already exists.\"}}"));

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOf(UsuarioDuplicadoException.class)
                .hasMessageContaining("ana@dominio.test");
    }

    @Test
    void unaRespuesta409DeGraphTambienEsDuplicado() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users"))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOf(UsuarioDuplicadoException.class);
    }

    @Test
    void otroErrorDeGraphNoRevelaLaPasswordNiElSecreto() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"Authorization_RequestDenied\",\"message\":\"Insufficient privileges\"}}"));

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOf(GraphException.class)
                .hasMessage("La aplicación no tiene permisos suficientes en Microsoft Entra ID")
                .hasMessageNotContaining("Insufficient privileges")
                .hasMessageNotContaining("Authorization_RequestDenied")
                .hasMessageNotContaining("Temporal-123")
                .hasMessageNotContaining("secreto-de-prueba");
    }

    @Test
    void siGraphFallaSinRespuestaDefinitivaBuscaYBorraElUsuarioQuePudoQuedarCreado() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT));
        servidor.expect(requestTo(containsString(GRAPH + "/users/ana%40dominio.test")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"u-huerfano\",\"userPrincipalName\":\"ana@dominio.test\"}",
                        MediaType.APPLICATION_JSON));
        esperarBorradoDeUsuario("u-huerfano");

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOfSatisfying(GraphException.class, ex -> assertThat(ex.getStatus()).isEqualTo(504));
        servidor.verify();
    }

    @Test
    void siElUsuarioNoQuedoCreadoLaLimpiezaNoBorraNadaYElErrorOriginalSePropaga() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        servidor.expect(requestTo(containsString(GRAPH + "/users/ana%40dominio.test")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOfSatisfying(GraphException.class, ex -> assertThat(ex.getStatus()).isEqualTo(500));
        servidor.verify();
    }

    @Test
    void unRechazoDefinitivo4xxNoIntentaLimpiarNada() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users")).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOf(GraphException.class);
        servidor.verify();
    }

    @Test
    void siFallaLaBusquedaDelHuerfanoElErrorOriginalSePropagaIgualmente() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        servidor.expect(requestTo(containsString(GRAPH + "/users/ana%40dominio.test")))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> cliente.crearUsuario("Ana Soto", "ana", "Temporal-123"))
                .isInstanceOfSatisfying(GraphException.class, ex -> assertThat(ex.getStatus()).isEqualTo(502));
    }

    @Test
    void siFallaQuitarLaAsignacionVieraSeRevierteLaNuevaYSePropagaElError() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users/u-1/appRoleAssignments"))
                .andRespond(withSuccess("{\"value\":[{\"id\":\"as-viejo\",\"resourceId\":\"sp-1\",\"appRoleId\":\"r-cliente\"}]}",
                        MediaType.APPLICATION_JSON));
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"as-nuevo\"}"));
        servidor.expect(requestTo(GRAPH + "/users/u-1/appRoleAssignments/as-viejo"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        servidor.expect(requestTo(GRAPH + "/users/u-1/appRoleAssignments/as-nuevo"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withNoContent());

        assertThatThrownBy(() -> cliente.reemplazarRol("u-1", "sp-1", "r-admin")).isInstanceOf(GraphException.class);
        servidor.verify();
    }

    @Test
    void laConfiguracionNoExponeElSecretoEnToString() {
        GraphProperties propiedades = new GraphProperties("t", "c", "secreto-de-prueba", "d.test", "api", null, null, null);

        assertThat(propiedades.toString()).doesNotContain("secreto-de-prueba").contains("clientSecret=****");
    }

    @Test
    void resuelveElServicioDeLaApiConSusRolesYLoCachea() {
        esperarToken();
        servidor.expect(requestTo(containsString(GRAPH + "/servicePrincipals?$filter=appId%20eq%20%27api-1%27&$select=id,appRoles")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"value":[{"id":"sp-1","appRoles":[
                          {"id":"r-admin","value":"ADMIN","isEnabled":true},
                          {"id":"r-cliente","value":"CLIENTE","isEnabled":true},
                          {"id":"r-off","value":"VIEJO","isEnabled":false}]}]}
                        """, MediaType.APPLICATION_JSON));

        ServicioApi api = cliente.resolverServicioApi();
        ServicioApi otraVez = cliente.resolverServicioApi();

        assertThat(api.id()).isEqualTo("sp-1");
        assertThat(api.rolId("ADMIN")).isEqualTo("r-admin");
        assertThat(api.rolId("CLIENTE")).isEqualTo("r-cliente");
        assertThatThrownBy(() -> api.rolId("VIEJO")).isInstanceOf(GraphException.class);
        assertThatThrownBy(() -> api.rolId("REPARTIDOR")).isInstanceOf(GraphException.class);
        assertThat(otraVez).isSameAs(api);
        servidor.verify();
    }

    @Test
    void laAsignacionDeRolSeReintentaCuandoGraphAunNoVeElUsuarioRecienCreado() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.principalId").value("u-1"))
                .andExpect(jsonPath("$.resourceId").value("sp-1"))
                .andExpect(jsonPath("$.appRoleId").value("r-admin"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"as-1\"}"));

        cliente.asignarRol("u-1", "sp-1", "r-admin");

        servidor.verify();
    }

    @Test
    void laAsignacionDeRolFallaTrasAgotarLosReintentos() {
        esperarToken();
        for (int i = 0; i < 5; i++) {
            servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND));
        }

        assertThatThrownBy(() -> cliente.asignarRol("u-1", "sp-1", "r-admin"))
                .isInstanceOf(GraphException.class);
        servidor.verify();
    }

    @Test
    void reemplazarElRolAsignaElNuevoYQuitaSoloLasAsignacionesViejasDeLaApi() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users/u-1/appRoleAssignments"))
                .andRespond(withSuccess("""
                        {"value":[
                          {"id":"as-viejo","resourceId":"sp-1","appRoleId":"r-cliente"},
                          {"id":"as-ajeno","resourceId":"sp-otra","appRoleId":"r-x"}]}
                        """, MediaType.APPLICATION_JSON));
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.appRoleId").value("r-admin"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"as-nuevo\"}"));
        servidor.expect(requestTo(GRAPH + "/users/u-1/appRoleAssignments/as-viejo"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withNoContent());

        cliente.reemplazarRol("u-1", "sp-1", "r-admin");

        servidor.verify();
    }

    @Test
    void reemplazarPorElMismoRolNoCreaUnaAsignacionDuplicada() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users/u-1/appRoleAssignments"))
                .andRespond(withSuccess("{\"value\":[{\"id\":\"as-1\",\"resourceId\":\"sp-1\",\"appRoleId\":\"r-admin\"}]}",
                        MediaType.APPLICATION_JSON));

        cliente.reemplazarRol("u-1", "sp-1", "r-admin");

        servidor.verify();
    }

    @Test
    void laAsignacionDeRolSeReintentaCuandoGraphRechazaLaReferenciaPorReplicacion() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"Request_BadRequest\",\"message\":\"Not a valid reference update.\"}}"));
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"id\":\"as-1\"}"));

        cliente.asignarRol("u-1", "sp-1", "r-admin");

        servidor.verify();
    }

    @Test
    void otroRechazo400DeLaAsignacionNoSeReintenta() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/servicePrincipals/sp-1/appRoleAssignedTo"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"Request_BadRequest\",\"message\":\"Invalid appRoleId.\"}}"));

        assertThatThrownBy(() -> cliente.asignarRol("u-1", "sp-1", "r-admin"))
                .isInstanceOf(GraphException.class);
        servidor.verify();
    }

    @Test
    void borrarUnUsuarioRecienCreadoReintentaMientrasGraphAunNoLoVe() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users/u-1")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        esperarBorradoDeUsuario("u-1");

        cliente.eliminarUsuarioRecienCreado("u-1");

        servidor.verify();
    }

    @Test
    void borrarUnUsuarioRecienCreadoFallaSiGraphNuncaLoVe() {
        esperarToken();
        for (int i = 0; i < 5; i++) {
            servidor.expect(requestTo(GRAPH + "/users/u-1")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        }

        assertThatThrownBy(() -> cliente.eliminarUsuarioRecienCreado("u-1"))
                .isInstanceOf(GraphException.class);
        servidor.verify();
    }

    @Test
    void eliminarUnUsuarioReintentaSiGraphAunNoReplicaLaCreacion() {
        esperarToken();
        servidor.expect(requestTo(GRAPH + "/users/u-1")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        esperarBorradoDeUsuario("u-1");

        cliente.eliminarUsuario("u-1");

        servidor.verify();
    }

    @Test
    void eliminarUnUsuarioQueGraphYaNoTieneNoEsUnError() {
        esperarToken();
        for (int i = 0; i < 5; i++) {
            servidor.expect(requestTo(GRAPH + "/users/u-1")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        }

        cliente.eliminarUsuario("u-1");

        servidor.verify();
    }

    @Test
    void siElTokenNoSePuedeObtenerLaOperacionFalla() {
        servidor.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_client\"}"));

        assertThatThrownBy(() -> cliente.eliminarUsuario("u-1"))
                .isInstanceOf(GraphException.class)
                .hasMessageNotContaining("secreto-de-prueba");
    }

    @Test
    void sinConfiguracionExigirConfiguradoLanzaGraphNoConfigurado() {
        GraphClient sinConfigurar = new GraphClient(RestClient.builder(),
                new GraphProperties("", null, "", "", "", null, null, null), reloj);

        assertThat(sinConfigurar.estaConfigurado()).isFalse();
        assertThatThrownBy(sinConfigurar::exigirConfigurado).isInstanceOf(GraphNoConfiguradoException.class);
    }
}
