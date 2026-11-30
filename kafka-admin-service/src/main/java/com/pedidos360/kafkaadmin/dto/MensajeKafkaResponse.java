package com.pedidos360.kafkaadmin.dto;

import java.time.Instant;
import java.util.Map;

public record MensajeKafkaResponse(
        int particion,
        long offset,
        Instant timestamp,
        String clave,
        String valor,
        boolean truncado,
        Map<String, String> headers) {
}
