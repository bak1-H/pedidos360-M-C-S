package com.pedidos360.usuarios.graph;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.pedidos360.usuarios.exception.UsuarioDuplicadoException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class GraphClient {

    private static final Logger log = LoggerFactory.getLogger(GraphClient.class);

    private static final Duration MARGEN_EXPIRACION = Duration.ofMinutes(2);
    private static final int INTENTOS_ASIGNACION = 5;
    private static final String SCOPE = "https://graph.microsoft.com/.default";

    private final RestClient restClient;
    private final GraphProperties propiedades;
    private final Clock reloj;

    private String token;
    private Instant tokenVenceEn = Instant.MIN;
    private volatile ServicioApi servicioApi;

    public GraphClient(RestClient.Builder builder, GraphProperties propiedades, Clock reloj) {
        this.restClient = builder.build();
        this.propiedades = propiedades;
        this.reloj = reloj;
    }

    public boolean estaConfigurado() {
        return propiedades.estaConfigurado();
    }

    public void exigirConfigurado() {
        if (!propiedades.estaConfigurado()) {
            throw new GraphNoConfiguradoException();
        }
    }

    public String dominioUsuarios() {
        return propiedades.userDomain();
    }

    public ServicioApi resolverServicioApi() {
        ServicioApi resuelto = servicioApi;
        if (resuelto != null) {
            return resuelto;
        }
        String filtro = "appId eq '" + propiedades.apiClientId() + "'";
        ServicePrincipals respuesta = ejecutar(() -> restClient.get()
                .uri(propiedades.graphUrl() + "/v1.0/servicePrincipals?$filter={filtro}&$select=id,appRoles", filtro)
                .headers(h -> h.setBearerAuth(obtenerToken()))
                .retrieve()
                .body(ServicePrincipals.class));
        if (respuesta == null || respuesta.value() == null || respuesta.value().isEmpty()) {
            throw new GraphException(502, "No se encontró la aplicación pedidos360-api en Microsoft Entra ID");
        }
        ServicePrincipal principal = respuesta.value().get(0);
        Map<String, String> roles = new LinkedHashMap<>();
        if (principal.appRoles() != null) {
            principal.appRoles().stream()
                    .filter(rol -> rol.value() != null && !rol.value().isBlank() && !Boolean.FALSE.equals(rol.isEnabled()))
                    .forEach(rol -> roles.put(rol.value(), rol.id()));
        }
        servicioApi = new ServicioApi(principal.id(), Map.copyOf(roles));
        return servicioApi;
    }

    public UsuarioGraph crearUsuario(String nombre, String alias, String passwordTemporal) {
        String upn = alias + "@" + propiedades.userDomain();
        Map<String, Object> cuerpo = Map.of(
                "accountEnabled", true,
                "displayName", nombre,
                "mailNickname", alias,
                "userPrincipalName", upn,
                "passwordProfile", Map.of(
                        "forceChangePasswordNextSignIn", true,
                        "password", passwordTemporal));
        try {
            UsuarioGraph creado = ejecutar(() -> restClient.post()
                    .uri(propiedades.graphUrl() + "/v1.0/users")
                    .headers(h -> h.setBearerAuth(obtenerToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(cuerpo)
                    .retrieve()
                    .body(UsuarioGraph.class));
            if (creado == null || creado.id() == null) {
                throw new GraphException(502, "Microsoft Graph no devolvió el usuario creado");
            }
            return creado;
        } catch (GraphException ex) {
            if (ex.esDuplicado() || ex.getStatus() == 409) {
                throw new UsuarioDuplicadoException("Ya existe un usuario " + upn + " en Microsoft Entra ID");
            }
            if (!ex.esRechazoDefinitivo()) {
                limpiarUsuarioHuerfano(upn);
            }
            throw ex;
        }
    }

    private void limpiarUsuarioHuerfano(String upn) {
        try {
            UsuarioGraph existente = ejecutar(() -> restClient.get()
                    .uri(propiedades.graphUrl() + "/v1.0/users/{upn}?$select=id,userPrincipalName", upn)
                    .headers(h -> h.setBearerAuth(obtenerToken()))
                    .retrieve()
                    .body(UsuarioGraph.class));
            if (existente != null && existente.id() != null) {
                eliminarUsuario(existente.id());
                log.warn("Se eliminó el usuario {} que quedó creado tras una respuesta incierta de Microsoft Graph", existente.id());
            }
        } catch (RuntimeException ex) {
            log.error("No se pudo comprobar si el usuario {} quedó creado en Microsoft Entra ID; revísalo a mano", upn);
        }
    }

    public String asignarRol(String usuarioId, String servicioId, String rolId) {
        GraphException ultima = null;
        for (int intento = 1; intento <= INTENTOS_ASIGNACION; intento++) {
            try {
                return crearAsignacion(usuarioId, servicioId, rolId);
            } catch (GraphException ex) {
                if (!ex.esReplicacionPendiente()) {
                    throw ex;
                }
                ultima = ex;
                pausarAntesDeReintentar(intento);
            }
        }
        throw ultima;
    }

    public void eliminarUsuarioRecienCreado(String usuarioId) {
        for (int intento = 1; intento <= INTENTOS_ASIGNACION; intento++) {
            try {
                ejecutar(() -> restClient.delete()
                        .uri(propiedades.graphUrl() + "/v1.0/users/{id}", usuarioId)
                        .headers(h -> h.setBearerAuth(obtenerToken()))
                        .retrieve()
                        .toBodilessEntity());
                return;
            } catch (GraphException ex) {
                if (ex.getStatus() != 404 || intento == INTENTOS_ASIGNACION) {
                    throw ex;
                }
                pausarAntesDeReintentar(intento);
            }
        }
    }

    public void reemplazarRol(String usuarioId, String servicioId, String rolId) {
        List<Asignacion> existentes = asignacionesDe(usuarioId).stream()
                .filter(asignacion -> servicioId.equals(asignacion.resourceId()))
                .toList();

        boolean yaAsignado = existentes.stream().anyMatch(asignacion -> rolId.equals(asignacion.appRoleId()));
        String nuevaAsignacionId = yaAsignado ? null : asignarRol(usuarioId, servicioId, rolId);
        try {
            existentes.stream()
                    .filter(asignacion -> !rolId.equals(asignacion.appRoleId()))
                    .forEach(asignacion -> eliminarAsignacion(usuarioId, asignacion.id()));
        } catch (GraphException ex) {
            revertirAsignacion(usuarioId, nuevaAsignacionId);
            throw ex;
        }
    }

    private void revertirAsignacion(String usuarioId, String asignacionId) {
        if (asignacionId == null) {
            return;
        }
        try {
            eliminarAsignacion(usuarioId, asignacionId);
        } catch (RuntimeException ex) {
            log.error("No se pudo revertir la nueva asignación de rol del usuario {}; revisa sus roles en Microsoft Entra ID", usuarioId);
        }
    }

    public void eliminarUsuario(String usuarioId) {
        try {
            eliminarUsuarioRecienCreado(usuarioId);
        } catch (GraphException ex) {
            if (ex.getStatus() != 404) {
                throw ex;
            }
        }
    }

    private String crearAsignacion(String usuarioId, String servicioId, String rolId) {
        Map<String, String> cuerpo = Map.of("principalId", usuarioId, "resourceId", servicioId, "appRoleId", rolId);
        Asignacion creada = ejecutar(() -> restClient.post()
                .uri(propiedades.graphUrl() + "/v1.0/servicePrincipals/{id}/appRoleAssignedTo", servicioId)
                .headers(h -> h.setBearerAuth(obtenerToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(cuerpo)
                .retrieve()
                .body(Asignacion.class));
        return creada == null ? null : creada.id();
    }

    private List<Asignacion> asignacionesDe(String usuarioId) {
        Asignaciones respuesta = ejecutar(() -> restClient.get()
                .uri(propiedades.graphUrl() + "/v1.0/users/{id}/appRoleAssignments", usuarioId)
                .headers(h -> h.setBearerAuth(obtenerToken()))
                .retrieve()
                .body(Asignaciones.class));
        return respuesta == null || respuesta.value() == null ? List.of() : respuesta.value();
    }

    private void eliminarAsignacion(String usuarioId, String asignacionId) {
        try {
            ejecutar(() -> restClient.delete()
                    .uri(propiedades.graphUrl() + "/v1.0/users/{u}/appRoleAssignments/{a}", usuarioId, asignacionId)
                    .headers(h -> h.setBearerAuth(obtenerToken()))
                    .retrieve()
                    .toBodilessEntity());
        } catch (GraphException ex) {
            if (ex.getStatus() != 404) {
                throw ex;
            }
        }
    }

    private synchronized String obtenerToken() {
        Instant ahora = reloj.instant();
        if (token != null && ahora.isBefore(tokenVenceEn)) {
            return token;
        }
        MultiValueMap<String, String> formulario = new LinkedMultiValueMap<>();
        formulario.add("grant_type", "client_credentials");
        formulario.add("client_id", propiedades.clientId());
        formulario.add("client_secret", propiedades.clientSecret());
        formulario.add("scope", SCOPE);

        TokenRespuesta respuesta = ejecutar(() -> restClient.post()
                .uri(propiedades.authorityUrl() + "/{tenant}/oauth2/v2.0/token", propiedades.tenantId())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formulario)
                .retrieve()
                .body(TokenRespuesta.class));
        if (respuesta == null || respuesta.accessToken() == null) {
            throw new GraphException(502, "Microsoft Entra ID no devolvió un token de acceso");
        }
        token = respuesta.accessToken();
        long segundos = respuesta.expiresIn() == null ? 300 : respuesta.expiresIn();
        tokenVenceEn = ahora.plusSeconds(segundos).minus(MARGEN_EXPIRACION);
        return token;
    }

    private <T> T ejecutar(Supplier<T> llamada) {
        try {
            return llamada.get();
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            String codigo = codigoDeError(ex);
            String detalle = detalleDeError(ex);
            log.warn("Microsoft Graph respondió {} ({}): {}", status.value(), codigo, detalle);
            boolean duplicado = status.value() == 400 && detalle.contains("already exists");
            boolean referenciaPendiente = status.value() == 400 && detalle.contains("Not a valid reference update");
            throw new GraphException(status.value(), mensajeGenerico(status.value()), duplicado, referenciaPendiente);
        } catch (RestClientException ex) {
            log.warn("No se pudo contactar Microsoft Graph: {}", ex.getClass().getSimpleName());
            throw new GraphException("No se pudo contactar Microsoft Entra ID", ex);
        }
    }

    private String codigoDeError(RestClientResponseException ex) {
        try {
            ErrorGraph error = ex.getResponseBodyAs(ErrorGraph.class);
            if (error != null && error.error() != null && error.error().code() != null) {
                return error.error().code();
            }
        } catch (RuntimeException ignorada) {
            return "desconocido";
        }
        return "desconocido";
    }

    private String mensajeGenerico(int status) {
        if (status == 401 || status == 403) {
            return "La aplicación no tiene permisos suficientes en Microsoft Entra ID";
        }
        if (status == 404) {
            return "No se encontró el recurso en Microsoft Entra ID";
        }
        if (status == 429) {
            return "Microsoft Entra ID está limitando las solicitudes; intenta nuevamente en unos minutos";
        }
        if (status >= 400 && status < 500) {
            return "Microsoft Entra ID rechazó los datos enviados";
        }
        return "Microsoft Entra ID no está disponible en este momento";
    }

    private String detalleDeError(RestClientResponseException ex) {
        try {
            ErrorGraph error = ex.getResponseBodyAs(ErrorGraph.class);
            if (error != null && error.error() != null && error.error().message() != null) {
                return error.error().message();
            }
        } catch (RuntimeException ignorada) {
            return "";
        }
        return "";
    }

    private void pausarAntesDeReintentar(int intento) {
        if (intento >= INTENTOS_ASIGNACION) {
            return;
        }
        try {
            Thread.sleep(propiedades.pausaReintentoMs() << (intento - 1));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new GraphException("La operación fue interrumpida", ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenRespuesta(@JsonProperty("access_token") String accessToken,
                                  @JsonProperty("expires_in") Long expiresIn) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ServicePrincipals(List<ServicePrincipal> value) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ServicePrincipal(String id, List<AppRole> appRoles) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record AppRole(String id, String value, Boolean isEnabled) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Asignaciones(List<Asignacion> value) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Asignacion(String id, String resourceId, String appRoleId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ErrorGraph(DetalleError error) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record DetalleError(String code, String message) {
    }
}
