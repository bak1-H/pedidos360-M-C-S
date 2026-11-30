package com.pedidos360.kafkaadmin.config;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;

import java.util.Map;
import java.util.function.Supplier;

@Configuration
@EnableConfigurationProperties(RecursosProtegidosProperties.class)
public class KafkaAdminConfig {

    @Bean(destroyMethod = "close")
    public Admin adminClient(KafkaAdmin kafkaAdmin) {
        return Admin.create(kafkaAdmin.getConfigurationProperties());
    }

    @Bean
    public Supplier<Consumer<byte[], byte[]>> consumidoresDeLectura(KafkaAdmin kafkaAdmin) {
        Object servidores = kafkaAdmin.getConfigurationProperties().get(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG);
        Map<String, Object> propiedades = Map.of(
                CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, servidores,
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class,
                ConsumerConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 8000);
        return () -> new KafkaConsumer<>(propiedades);
    }
}
