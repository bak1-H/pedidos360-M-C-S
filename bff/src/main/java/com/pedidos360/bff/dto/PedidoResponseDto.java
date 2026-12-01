package com.pedidos360.bff.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record PedidoResponseDto(
        UUID id,
        UUID clienteId,
        String estado,
        String direccionOrigen,
        String direccionDestino,
        String destinatarioNombre,
        String destinatarioTelefono,
        String indicacionesEntrega,
        Double latitudOrigen,
        Double longitudOrigen,
        Double latitudDestino,
        Double longitudDestino,
        LocalDateTime fechaCreacion,
        List<DetallePedidoDto> detalles,
        PaqueteDto paquete) {
}
