package com.pedidos360.bff.controller;

import com.pedidos360.bff.client.EnviosClient;
import com.pedidos360.bff.client.PedidosClient;
import com.pedidos360.bff.client.UsuariosClient;
import com.pedidos360.bff.dto.CambioEstadoEnvioDto;
import com.pedidos360.bff.dto.EnvioRequestDto;
import com.pedidos360.bff.dto.EnvioResponseDto;
import com.pedidos360.bff.exception.AccesoNoAutorizadoException;
import com.pedidos360.bff.exception.PedidoNoAsignableException;
import com.pedidos360.bff.exception.RecursoNoEncontradoException;
import com.pedidos360.bff.security.IdentidadInterna;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/bff/envios")
@RequiredArgsConstructor
public class EnviosBffController {

    private static final String ESTADO_PEDIDO_ASIGNABLE = "CREADO";

    private final EnviosClient enviosClient;
    private final UsuariosClient usuariosClient;
    private final PedidosClient pedidosClient;

    @GetMapping
    public List<EnvioResponseDto> listarTodos(@AuthenticationPrincipal Jwt jwt) {
        return enviosClient.listarTodos(IdentidadInterna.desde(jwt));
    }

    @PostMapping
    public ResponseEntity<EnvioResponseDto> crear(
            @Valid @RequestBody EnvioRequestDto request,
            @AuthenticationPrincipal Jwt jwt) {

        IdentidadInterna identidad = IdentidadInterna.desde(jwt);
        exigirPedidoAsignable(request.pedidoId(), identidad);

        EnvioResponseDto creado = enviosClient.crear(request, identidad);
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    @PatchMapping("/{id}/estado")
    public EnvioResponseDto cambiarEstado(
            @PathVariable UUID id,
            @Valid @RequestBody CambioEstadoEnvioDto cambio,
            @AuthenticationPrincipal Jwt jwt) {

        IdentidadInterna identidad = IdentidadInterna.desde(jwt);

        if (!identidad.esAdmin()) {
            EnvioResponseDto envio = enviosClient.buscarPorId(id, identidad)
                    .orElseThrow(() -> new RecursoNoEncontradoException("Envío no encontrado: " + id));

            UUID repartidorId = usuariosClient.resolverUsuarioInternoId(identidad);
            if (!repartidorId.equals(envio.repartidorId())) {
                throw new AccesoNoAutorizadoException("El envío no está asignado al repartidor autenticado");
            }
        }

        return enviosClient.cambiarEstado(id, cambio, identidad);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        enviosClient.eliminar(id, IdentidadInterna.desde(jwt));
        return ResponseEntity.noContent().build();
    }

    private void exigirPedidoAsignable(UUID pedidoId, IdentidadInterna identidad) {
        boolean asignable = pedidosClient.buscarPorId(pedidoId, identidad)
                .map(pedido -> ESTADO_PEDIDO_ASIGNABLE.equals(pedido.estado()))
                .orElse(false);
        if (!asignable) {
            throw new PedidoNoAsignableException();
        }
    }

    @GetMapping("/mios")
    public List<EnvioResponseDto> misEnvios(@AuthenticationPrincipal Jwt jwt) {
        IdentidadInterna identidad = IdentidadInterna.desde(jwt);
        UUID repartidorId = usuariosClient.resolverUsuarioInternoId(identidad);
        return enviosClient.buscarPorRepartidor(repartidorId, identidad);
    }
}
