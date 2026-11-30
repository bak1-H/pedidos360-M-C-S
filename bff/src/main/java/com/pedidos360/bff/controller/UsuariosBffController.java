package com.pedidos360.bff.controller;

import com.pedidos360.bff.client.UsuariosClient;
import com.pedidos360.bff.dto.UsuarioDto;
import com.pedidos360.bff.exception.ConflictoException;
import com.pedidos360.bff.security.IdentidadInterna;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
