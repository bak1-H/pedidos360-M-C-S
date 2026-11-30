package com.pedidos360.bff.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ActualizarRolRequest(
        @NotBlank(message = "rol es obligatorio")
        @Pattern(regexp = "ADMIN|REPARTIDOR|CLIENTE", message = "rol debe ser ADMIN, REPARTIDOR o CLIENTE")
        String rol) {
}
