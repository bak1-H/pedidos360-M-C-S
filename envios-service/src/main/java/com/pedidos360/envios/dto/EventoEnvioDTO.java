package com.pedidos360.envios.dto;

import java.time.LocalDateTime;

public record EventoEnvioDTO(String estado, String descripcion, LocalDateTime timestamp) {
}
