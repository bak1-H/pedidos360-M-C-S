package com.pedidos360.bff.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record UsuarioCreadoDto(
        UUID id,
        String azureAdObjectId,
        String nombre,
        String email,
        String rol,
        LocalDateTime fechaCreacion,
        boolean creadoPorApp,
        String passwordTemporal) {
}
