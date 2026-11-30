package com.pedidos360.bff.client;

import com.pedidos360.bff.dto.ActualizarRolRequest;
import com.pedidos360.bff.dto.CrearUsuarioEntraRequest;
import com.pedidos360.bff.dto.CrearUsuarioRequest;
import com.pedidos360.bff.dto.UsuarioCreadoDto;
import com.pedidos360.bff.dto.UsuarioDto;
import com.pedidos360.bff.exception.RecursoNoEncontradoException;
import com.pedidos360.bff.exception.UsuariosRechazoException;
import com.pedidos360.bff.security.IdentidadInterna;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class UsuariosClient {

    private static final ParameterizedTypeReference<Map<String, Object>> MAPA =
            new ParameterizedTypeReference<>() {
            };

    private static final String MENSAJE_POR_DEFECTO = "El servicio de usuarios rechazó la solicitud";

    private final WebClient usuariosWebClient;

    public Optional<UsuarioDto> buscarPorOid(IdentidadInterna identidad) {
        try {
            UsuarioDto usuario = usuariosWebClient.get()
                    .uri("/internal/usuarios/{oid}", identidad.oid())
                    .headers(identidad::aplicar)
                    .retrieve()
                    .bodyToMono(UsuarioDto.class)
                    .block();
            return Optional.ofNullable(usuario);

        } catch (WebClientResponseException.NotFound e) {
            // Primer ingreso: el perfil todavia no existe.
            return Optional.empty();
        }
    }

    public UsuarioDto crear(CrearUsuarioRequest request, IdentidadInterna identidad) {
        return usuariosWebClient.post()
                .uri("/internal/usuarios")
                .headers(identidad::aplicar)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(UsuarioDto.class)
                .block();
    }

    /** Traduce el oid de Azure AD al UUID interno que usan pedidos y envios. */
    public UUID resolverUsuarioInternoId(IdentidadInterna identidad) {
        return buscarPorOid(identidad)
                .map(UsuarioDto::id)
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Perfil no encontrado. Llame primero a GET /bff/me."));
    }

    public UsuarioDto actualizarRol(UUID id, String rol, IdentidadInterna identidad) {
        return usuariosWebClient.patch()
                .uri("/internal/usuarios/{id}/rol", id)
                .headers(identidad::aplicar)
                .bodyValue(new ActualizarRolRequest(rol))
                .retrieve()
                .bodyToMono(UsuarioDto.class)
                .block();
    }

    public List<UsuarioDto> listar(IdentidadInterna identidad) {
        return usuariosWebClient.get()
                .uri("/internal/usuarios")
                .headers(identidad::aplicar)
                .retrieve()
                .bodyToFlux(UsuarioDto.class)
                .collectList()
                .block();
    }

    public UsuarioCreadoDto crearEnEntra(CrearUsuarioEntraRequest request, IdentidadInterna identidad) {
        return enviar(usuariosWebClient.post()
                .uri("/internal/usuarios/entra")
                .headers(identidad::aplicar)
                .bodyValue(request))
                .bodyToMono(UsuarioCreadoDto.class)
                .block();
    }

    public UsuarioDto cambiarRolEnEntra(UUID id, String rol, IdentidadInterna identidad) {
        try {
            return enviar(usuariosWebClient.patch()
                    .uri("/internal/usuarios/{id}/rol-entra", id)
                    .headers(identidad::aplicar)
                    .bodyValue(new ActualizarRolRequest(rol)))
                    .bodyToMono(UsuarioDto.class)
                    .block();
        } catch (UsuariosRechazoException e) {
            throw noEncontradoSiCorresponde(e, id);
        }
    }

    public void eliminar(UUID id, IdentidadInterna identidad) {
        try {
            enviar(usuariosWebClient.delete()
                    .uri("/internal/usuarios/{id}", id)
                    .headers(identidad::aplicar))
                    .toBodilessEntity()
                    .block();
        } catch (UsuariosRechazoException e) {
            throw noEncontradoSiCorresponde(e, id);
        }
    }

    private RuntimeException noEncontradoSiCorresponde(UsuariosRechazoException e, UUID id) {
        if (e.getStatus() == HttpStatus.NOT_FOUND.value()) {
            return new RecursoNoEncontradoException("Usuario no encontrado: " + id);
        }
        return e;
    }

    private WebClient.ResponseSpec enviar(WebClient.RequestHeadersSpec<?> solicitud) {
        return solicitud.retrieve().onStatus(this::esRechazoReenviable, this::rechazo);
    }

    private boolean esRechazoReenviable(HttpStatusCode status) {
        int codigo = status.value();
        boolean rechazoDelCliente = status.is4xxClientError()
                && codigo != HttpStatus.UNAUTHORIZED.value()
                && codigo != HttpStatus.FORBIDDEN.value();
        return rechazoDelCliente
                || codigo == HttpStatus.BAD_GATEWAY.value()
                || codigo == HttpStatus.SERVICE_UNAVAILABLE.value();
    }

    private Mono<UsuariosRechazoException> rechazo(ClientResponse respuesta) {
        int status = respuesta.statusCode().value();
        return respuesta.bodyToMono(MAPA)
                .defaultIfEmpty(Map.of())
                .onErrorReturn(Map.of())
                .map(cuerpo -> new UsuariosRechazoException(
                        status,
                        String.valueOf(cuerpo.getOrDefault("codigo", "USUARIOS_RECHAZO")),
                        String.valueOf(cuerpo.getOrDefault("mensaje", MENSAJE_POR_DEFECTO))));
    }
}
