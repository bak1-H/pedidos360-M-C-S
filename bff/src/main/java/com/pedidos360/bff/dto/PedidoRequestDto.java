package com.pedidos360.bff.dto;

import java.util.List;
import java.util.UUID;

public record PedidoRequestDto(
        UUID clienteId,
        String direccionOrigen,
        String direccionDestino,
        String destinatarioNombre,
        String destinatarioTelefono,
        String indicacionesEntrega,
        List<DetallePedidoDto> detalles,
        PaqueteDto paquete) {

    public static PedidoRequestDto desde(UUID clienteId, CrearPedidoRequest request) {
        return new PedidoRequestDto(
                clienteId,
                request.direccionOrigen(),
                request.direccionDestino(),
                request.destinatarioNombre(),
                request.destinatarioTelefono(),
                request.indicacionesEntrega(),
                request.detalles(),
                request.paquete());
    }
}
