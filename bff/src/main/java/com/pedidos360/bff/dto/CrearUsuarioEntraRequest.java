package com.pedidos360.bff.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CrearUsuarioEntraRequest(
        @NotBlank(message = "nombre es obligatorio")
        @Size(max = 150, message = "nombre admite hasta 150 caracteres")
        String nombre,

        @NotBlank(message = "alias es obligatorio")
        @Pattern(regexp = "^[A-Za-z0-9]([A-Za-z0-9._-]{0,62}[A-Za-z0-9])?$",
                message = "alias solo admite letras, números, punto, guion y guion bajo, empezar y terminar con letra o número (máximo 64)")
        String alias,

        @NotBlank(message = "rol es obligatorio")
        @Pattern(regexp = "ADMIN|REPARTIDOR|CLIENTE", message = "rol debe ser ADMIN, REPARTIDOR o CLIENTE")
        String rol) {
}
