package com.pedidos360.kafkaadmin.service;

import com.pedidos360.kafkaadmin.dto.MensajeKafkaResponse;
import com.pedidos360.kafkaadmin.exception.RecursoNoEncontradoException;
import com.pedidos360.kafkaadmin.exception.SolicitudInvalidaException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.apache.kafka.common.internals.KafkaFutureImpl;
import org.apache.kafka.common.record.TimestampType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MensajesTopicoServiceTest {

    private static final String TOPICO = "pedidos360.pedidos.eventos";

    @Mock
    private Admin admin;

    private MockConsumer<byte[], byte[]> consumidor;

    private MensajesTopicoService service(int particiones, long inicio, long fin) {
        topicoExiste(particiones);
        consumidor = new MockConsumer<>(OffsetResetStrategy.EARLIEST) {
            @Override
            public synchronized void assign(Collection<TopicPartition> asignadas) {
                super.assign(asignadas);
                asignadas.forEach(tp -> {
                    updateBeginningOffsets(Map.of(tp, inicio));
                    updateEndOffsets(Map.of(tp, fin));
                    for (long offset = inicio; offset < fin; offset++) {
                        addRecord(registro(tp, offset, 1_000L * offset + tp.partition(), "valor-" + offset, null));
                    }
                });
            }
        };
        return new MensajesTopicoService(admin, () -> consumidor);
    }

    private ConsumerRecord<byte[], byte[]> registro(TopicPartition tp, long offset, long timestamp, String valor, byte[] valorBytes) {
        byte[] cuerpo = valorBytes != null ? valorBytes : valor.getBytes(StandardCharsets.UTF_8);
        ConsumerRecord<byte[], byte[]> registro = new ConsumerRecord<>(tp.topic(), tp.partition(), offset, timestamp,
                TimestampType.CREATE_TIME, 3, cuerpo.length, "clave".getBytes(StandardCharsets.UTF_8), cuerpo,
                new org.apache.kafka.common.header.internals.RecordHeaders(List.of(
                        new RecordHeader("origen", "test".getBytes(StandardCharsets.UTF_8)))),
                Optional.empty());
        return registro;
    }

    private void topicoExiste(int particiones) {
        Node nodo = new Node(1, "kafka1", 9092);
        List<TopicPartitionInfo> info = IntStream.range(0, particiones)
                .mapToObj(i -> new TopicPartitionInfo(i, nodo, List.of(nodo), List.of(nodo)))
                .toList();
        DescribeTopicsResult resultado = mock(DescribeTopicsResult.class);
        when(resultado.allTopicNames()).thenReturn(
                KafkaFuture.completedFuture(Map.of(TOPICO, new TopicDescription(TOPICO, false, info))));
        when(admin.describeTopics(List.of(TOPICO))).thenReturn(resultado);
    }

    @Test
    void devuelveSoloLosUltimosMensajesOrdenadosPorTimestampDescendente() {
        List<MensajeKafkaResponse> mensajes = service(1, 0, 50).ultimosMensajes(TOPICO, 5, null);

        assertThat(mensajes).extracting(MensajeKafkaResponse::offset).containsExactly(49L, 48L, 47L, 46L, 45L);
        assertThat(mensajes.get(0).valor()).isEqualTo("valor-49");
        assertThat(mensajes.get(0).clave()).isEqualTo("clave");
        assertThat(mensajes.get(0).headers()).containsEntry("origen", "test");
    }

    @Test
    void respetaElInicioDeLaParticionCuandoHayMenosMensajesQueElLimite() {
        List<MensajeKafkaResponse> mensajes = service(1, 10, 13).ultimosMensajes(TOPICO, 20, null);

        assertThat(mensajes).extracting(MensajeKafkaResponse::offset).containsExactly(12L, 11L, 10L);
    }

    @Test
    void mezclaParticionesYRecortaAlLimiteGlobal() {
        List<MensajeKafkaResponse> mensajes = service(3, 0, 10).ultimosMensajes(TOPICO, 4, null);

        assertThat(mensajes).hasSize(4);
        assertThat(mensajes).extracting(MensajeKafkaResponse::timestamp).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    void conParticionSoloLeeEsaParticion() {
        List<MensajeKafkaResponse> mensajes = service(3, 0, 10).ultimosMensajes(TOPICO, 20, 2);

        assertThat(mensajes).hasSize(10).allMatch(m -> m.particion() == 2);
    }

    @Test
    void unaParticionInexistenteEsUnaSolicitudInvalida() {
        MensajesTopicoService service = service(2, 0, 10);

        assertThatThrownBy(() -> service.ultimosMensajes(TOPICO, 20, 7))
                .isInstanceOf(SolicitudInvalidaException.class);
    }

    @Test
    void unTopicoVacioDevuelveListaVacia() {
        assertThat(service(1, 5, 5).ultimosMensajes(TOPICO, 20, null)).isEmpty();
    }

    @Test
    void truncaLosValoresMayoresACuatroKilobytes() {
        topicoExiste(1);
        TopicPartition tp = new TopicPartition(TOPICO, 0);
        byte[] grande = "x".repeat(5000).getBytes(StandardCharsets.UTF_8);
        consumidor = new MockConsumer<>(OffsetResetStrategy.EARLIEST) {
            @Override
            public synchronized void assign(Collection<TopicPartition> asignadas) {
                super.assign(asignadas);
                updateBeginningOffsets(Map.of(tp, 0L));
                updateEndOffsets(Map.of(tp, 1L));
                addRecord(registro(tp, 0, 1L, null, grande));
            }
        };

        List<MensajeKafkaResponse> mensajes = new MensajesTopicoService(admin, () -> consumidor)
                .ultimosMensajes(TOPICO, 20, null);

        assertThat(mensajes.get(0).valor()).hasSize(MensajesTopicoService.BYTES_MAXIMOS_VALOR);
        assertThat(mensajes.get(0).truncado()).isTrue();
    }

    @Test
    void rechazaLimitesFueraDeRango() {
        MensajesTopicoService service = new MensajesTopicoService(admin, () -> consumidor);

        assertThatThrownBy(() -> service.ultimosMensajes(TOPICO, 0, null)).isInstanceOf(SolicitudInvalidaException.class);
        assertThatThrownBy(() -> service.ultimosMensajes(TOPICO, 101, null)).isInstanceOf(SolicitudInvalidaException.class);
    }

    @Test
    void unTopicoInexistenteLanzaNoEncontrado() {
        KafkaFutureImpl<Map<String, TopicDescription>> falla = new KafkaFutureImpl<>();
        falla.completeExceptionally(new UnknownTopicOrPartitionException());
        DescribeTopicsResult resultado = mock(DescribeTopicsResult.class);
        when(resultado.allTopicNames()).thenReturn(falla);
        when(admin.describeTopics(List.of("no.existe"))).thenReturn(resultado);

        assertThatThrownBy(() -> new MensajesTopicoService(admin, () -> consumidor).ultimosMensajes("no.existe", 20, null))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void cierraElConsumidorAlTerminar() {
        service(1, 0, 3).ultimosMensajes(TOPICO, 20, null);

        assertThat(consumidor.closed()).isTrue();
    }
}
