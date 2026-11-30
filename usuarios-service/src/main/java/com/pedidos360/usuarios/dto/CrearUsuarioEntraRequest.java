package com.pedidos360.usuarios.dto;

import com.pedidos360.usuarios.model.Rol;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

        @NotNull(message = "rol es obligatorio")
        Rol rol) {
}
