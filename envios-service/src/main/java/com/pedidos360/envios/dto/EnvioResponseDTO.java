package com.pedidos360.envios.dto;

import com.pedidos360.envios.model.EstadoEnvio;
import com.pedidos360.envios.model.Envio;
import com.pedidos360.envios.model.EventoEnvio;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record EnvioResponseDTO(
        UUID id,
        UUID pedidoId,
        UUID repartidorId,
        EstadoEnvio estadoEnvio,
        LocalDateTime fechaAsignacion,
        LocalDateTime fechaEntregaEstimada,
        List<EventoEnvioDTO> historial
) {

    public static EnvioResponseDTO from(Envio envio) {
        return new EnvioResponseDTO(
                envio.getId(),
                envio.getPedidoId(),
                envio.getRepartidorId(),
                envio.getEstadoEnvio(),
                envio.getFechaAsignacion(),
                envio.getFechaEntregaEstimada(),
                envio.getEventos().stream()
                        .sorted(Comparator.comparing(EventoEnvio::getTimestamp))
                        .map(e -> new EventoEnvioDTO(e.getEstado() == null ? null : e.getEstado().name(), e.getDescripcion(), e.getTimestamp()))
                        .toList()
        );
    }
}
