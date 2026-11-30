package com.pedidos360.envios.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record EnvioEliminadoEvent(
        UUID envioId,
        UUID pedidoId,
        LocalDateTime fecha
) {
}
