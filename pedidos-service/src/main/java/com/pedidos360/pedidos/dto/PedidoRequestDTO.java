package com.pedidos360.pedidos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record PedidoRequestDTO(
        @NotNull UUID clienteId,
        @NotBlank String direccionOrigen,
        @NotBlank String direccionDestino,
        @NotBlank @Size(max = 100) String destinatarioNombre,
        @NotBlank @Pattern(regexp = "^([+]?56)?[ ]?9[ ]?[0-9]{4}[ ]?[0-9]{4}$", message = "Teléfono móvil chileno inválido") String destinatarioTelefono,
        @Size(max = 200) String indicacionesEntrega,
        @NotEmpty List<@Valid DetallePedidoDTO> detalles,
        @NotNull @Valid PaqueteDTO paquete
) {
}
