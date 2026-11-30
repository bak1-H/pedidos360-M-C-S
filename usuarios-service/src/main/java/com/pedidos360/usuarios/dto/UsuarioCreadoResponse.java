package com.pedidos360.usuarios.dto;

import com.pedidos360.usuarios.model.Rol;

import java.time.LocalDateTime;
import java.util.UUID;

public record UsuarioCreadoResponse(
        UUID id,
        String azureAdObjectId,
        String nombre,
        String email,
        Rol rol,
        LocalDateTime fechaCreacion,
        boolean creadoPorApp,
        String passwordTemporal) {

    public static UsuarioCreadoResponse desde(UsuarioResponse usuario, String passwordTemporal) {
        return new UsuarioCreadoResponse(
                usuario.id(),
                usuario.azureAdObjectId(),
                usuario.nombre(),
                usuario.email(),
                usuario.rol(),
                usuario.fechaCreacion(),
                usuario.creadoPorApp(),
                passwordTemporal);
    }
}
