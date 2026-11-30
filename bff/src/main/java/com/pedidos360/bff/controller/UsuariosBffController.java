package com.pedidos360.bff.controller;

import com.pedidos360.bff.client.UsuariosClient;
import com.pedidos360.bff.dto.ActualizarRolRequest;
import com.pedidos360.bff.dto.CrearUsuarioEntraRequest;
import com.pedidos360.bff.dto.UsuarioCreadoDto;
import com.pedidos360.bff.dto.UsuarioDto;
import com.pedidos360.bff.exception.ConflictoException;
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
@RequestMapping("/bff")
@RequiredArgsConstructor
public class UsuariosBffController {

    private final UsuariosClient usuariosClient;

    @GetMapping("/usuarios")
    public List<UsuarioDto> listar(@AuthenticationPrincipal Jwt jwt) {
        return usuariosClient.listar(IdentidadInterna.desde(jwt));
    }

    @PostMapping("/usuarios")
    public ResponseEntity<UsuarioCreadoDto> crear(
            @Valid @RequestBody CrearUsuarioEntraRequest request, @AuthenticationPrincipal Jwt jwt) {
        UsuarioCreadoDto creado = usuariosClient.crearEnEntra(request, IdentidadInterna.desde(jwt));
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    @PatchMapping("/usuarios/{id}/rol")
    public UsuarioDto actualizarRol(@PathVariable UUID id,
                                    @Valid @RequestBody ActualizarRolRequest request,
                                    @AuthenticationPrincipal Jwt jwt) {
        IdentidadInterna identidad = IdentidadInterna.desde(jwt);
        if (id.equals(usuariosClient.resolverUsuarioInternoId(identidad))) {
            throw new ConflictoException("No puedes cambiar tu propio rol");
        }
        return usuariosClient.cambiarRolEnEntra(id, request.rol(), identidad);
    }

    @DeleteMapping("/usuarios/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        IdentidadInterna identidad = IdentidadInterna.desde(jwt);
        if (id.equals(usuariosClient.resolverUsuarioInternoId(identidad))) {
            throw new ConflictoException("No puedes eliminar tu propio usuario");
        }
        usuariosClient.eliminar(id, identidad);
        return ResponseEntity.noContent().build();
    }
}
