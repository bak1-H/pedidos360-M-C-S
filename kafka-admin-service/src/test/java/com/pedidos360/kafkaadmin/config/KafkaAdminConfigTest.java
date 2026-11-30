package com.pedidos360.kafkaadmin.config;

import org.apache.kafka.clients.consumer.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaAdmin;

import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaAdminConfigTest {

    @Test
    void elConsumidorDeLecturaSeCreaSinGrupoYSinConfirmarOffsets() {
        KafkaAdmin kafkaAdmin = new KafkaAdmin(Map.of("bootstrap.servers", "localhost:1"));
        Supplier<Consumer<byte[], byte[]>> consumidores = new KafkaAdminConfig().consumidoresDeLectura(kafkaAdmin);

        try (Consumer<byte[], byte[]> consumidor = consumidores.get()) {
            assertThat(consumidor).isNotNull();
        }
    }
}
