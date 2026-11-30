package com.pedidos360.kafkaadmin.service;

import com.pedidos360.kafkaadmin.dto.MensajeKafkaResponse;
import com.pedidos360.kafkaadmin.dto.PatronesKafka;
import com.pedidos360.kafkaadmin.exception.SolicitudInvalidaException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static com.pedidos360.kafkaadmin.service.EsperaKafka.esperar;

@Service
public class MensajesTopicoService {

    static final int LIMITE_MAXIMO = 100;
    static final int BYTES_MAXIMOS_VALOR = 4096;
    static final Duration TIEMPO_MAXIMO = Duration.ofSeconds(8);
    private static final Duration TIEMPO_SONDEO = Duration.ofMillis(500);

    private final Admin admin;
    private final Supplier<Consumer<byte[], byte[]>> consumidores;

    public MensajesTopicoService(Admin admin, Supplier<Consumer<byte[], byte[]>> consumidores) {
        this.admin = admin;
        this.consumidores = consumidores;
    }

    public List<MensajeKafkaResponse> ultimosMensajes(String nombre, int limite, Integer particion) {
        validar(nombre, limite);
        List<TopicPartition> particiones = particionesDe(nombre, particion);

        try (Consumer<byte[], byte[]> consumidor = consumidores.get()) {
            return leer(consumidor, particiones, limite);
        }
    }

    private void validar(String nombre, int limite) {
        if (nombre == null || !nombre.matches(PatronesKafka.NOMBRE) || nombre.equals(".") || nombre.equals("..")) {
            throw new SolicitudInvalidaException(
                    "nombre solo admite letras, números, punto, guion y guion bajo (máximo 249)");
        }
        if (limite < 1 || limite > LIMITE_MAXIMO) {
            throw new SolicitudInvalidaException("limite debe estar entre 1 y " + LIMITE_MAXIMO);
        }
    }

    private List<TopicPartition> particionesDe(String nombre, Integer particion) {
        TopicDescription descripcion = esperar(admin.describeTopics(List.of(nombre)).allTopicNames()).get(nombre);
        List<TopicPartition> todas = descripcion.partitions().stream()
                .map(info -> new TopicPartition(nombre, info.partition()))
                .toList();
        if (particion == null) {
            return todas;
        }
        TopicPartition elegida = new TopicPartition(nombre, particion);
        if (!todas.contains(elegida)) {
            throw new SolicitudInvalidaException("El tópico " + nombre + " no tiene la partición " + particion);
        }
        return List.of(elegida);
    }

    private List<MensajeKafkaResponse> leer(Consumer<byte[], byte[]> consumidor, List<TopicPartition> particiones, int limite) {
        consumidor.assign(particiones);
        Map<TopicPartition, Long> inicios = consumidor.beginningOffsets(particiones);
        Map<TopicPartition, Long> finales = consumidor.endOffsets(particiones);

        Map<TopicPartition, Long> pendientes = new LinkedHashMap<>();
        for (TopicPartition tp : particiones) {
            long fin = finales.get(tp);
            long desde = Math.max(fin - limite, inicios.get(tp));
            if (desde < fin) {
                consumidor.seek(tp, desde);
                pendientes.put(tp, fin);
            }
        }

        List<MensajeKafkaResponse> mensajes = new ArrayList<>();
        long vence = System.nanoTime() + TIEMPO_MAXIMO.toNanos();
        while (!pendientes.isEmpty() && System.nanoTime() < vence) {
            for (ConsumerRecord<byte[], byte[]> registro : consumidor.poll(TIEMPO_SONDEO)) {
                TopicPartition tp = new TopicPartition(registro.topic(), registro.partition());
                Long fin = pendientes.get(tp);
                if (fin != null && registro.offset() < fin) {
                    mensajes.add(convertir(registro));
                }
            }
            pendientes.entrySet().removeIf(entrada -> consumidor.position(entrada.getKey()) >= entrada.getValue());
        }

        return mensajes.stream()
                .sorted(Comparator.comparing(MensajeKafkaResponse::timestamp).reversed()
                        .thenComparing(Comparator.comparingLong(MensajeKafkaResponse::offset).reversed()))
                .limit(limite)
                .toList();
    }

    private MensajeKafkaResponse convertir(ConsumerRecord<byte[], byte[]> registro) {
        byte[] valor = registro.value();
        boolean truncado = valor != null && valor.length > BYTES_MAXIMOS_VALOR;
        String texto = valor == null ? null
                : new String(valor, 0, Math.min(valor.length, BYTES_MAXIMOS_VALOR), StandardCharsets.UTF_8);
        String clave = registro.key() == null ? null : new String(registro.key(), StandardCharsets.UTF_8);

        Map<String, String> headers = new LinkedHashMap<>();
        for (Header header : registro.headers()) {
            headers.put(header.key(), header.value() == null ? null : new String(header.value(), StandardCharsets.UTF_8));
        }
        return new MensajeKafkaResponse(registro.partition(), registro.offset(),
                Instant.ofEpochMilli(registro.timestamp()), clave, texto, truncado, headers);
    }
}
