package com.pedidos360.pedidos.service;

import com.pedidos360.pedidos.dto.DetallePedidoDTO;
import com.pedidos360.pedidos.dto.PaqueteDTO;
import com.pedidos360.pedidos.dto.PedidoRequestDTO;
import com.pedidos360.pedidos.dto.PedidoResponseDTO;
import com.pedidos360.pedidos.event.PedidoCreadoEvent;
import com.pedidos360.pedidos.geocoding.Coordenadas;
import com.pedidos360.pedidos.model.Pedido;
import com.pedidos360.pedidos.model.TipoPaquete;
import com.pedidos360.pedidos.repository.PedidoRepository;
import jakarta.persistence.EntityNotFoundException;
import com.pedidos360.pedidos.dto.ActualizarPedidoDTO;
import com.pedidos360.pedidos.model.DetallePedido;
import com.pedidos360.pedidos.model.EstadoPedido;
import com.pedidos360.pedidos.model.Paquete;
import com.pedidos360.pedidos.exception.OperacionNoPermitidaException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.Mockito.never;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PedidoServiceTest {

    private static final Geocodificacion SIN_COORDENADAS = new Geocodificacion(Optional.empty());

    @Mock
    private PedidoRepository pedidoRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Test
    void creaPedidoConDetalleYPaquete() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        PedidoRequestDTO request = new PedidoRequestDTO(
                UUID.randomUUID(),
                "Av. Siempre Viva 123",
                "Calle Falsa 456",
                "Ana Perez",
                "+56 9 1234 5678",
                "Depto 302",
                List.of(new DetallePedidoDTO("Notebook", 1, BigDecimal.valueOf(500000))),
                new PaqueteDTO(BigDecimal.valueOf(2.5), BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.CAJA), null, null, null, null
        );

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        when(pedidoRepository.save(captor.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        PedidoResponseDTO response = service.crear(request, SIN_COORDENADAS, SIN_COORDENADAS);

        Pedido guardado = captor.getValue();
        assertThat(guardado.getDetalles()).hasSize(1);
        assertThat(guardado.getPaquete()).isNotNull();
        assertThat(guardado.getPaquete().getPedido()).isSameAs(guardado);
        assertThat(response.direccionOrigen()).isEqualTo("Av. Siempre Viva 123");
        assertThat(guardado.getDestinatarioNombre()).isEqualTo("Ana Perez");
        assertThat(response.destinatarioNombre()).isEqualTo("Ana Perez");
        assertThat(response.destinatarioTelefono()).isEqualTo("+56 9 1234 5678");
        assertThat(response.indicacionesEntrega()).isEqualTo("Depto 302");
        verify(eventPublisher).publishEvent(any(PedidoCreadoEvent.class));
    }

    private PedidoRequestDTO solicitudDeCreacion() {
        return new PedidoRequestDTO(
                UUID.randomUUID(),
                "Av. Siempre Viva 123",
                "Calle Falsa 456",
                "Ana Perez",
                "+56 9 1234 5678",
                null,
                List.of(new DetallePedidoDTO("Notebook", 1, BigDecimal.valueOf(500000))),
                new PaqueteDTO(BigDecimal.valueOf(2.5), BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.CAJA), null, null, null, null);
    }

    @Test
    void creaPedidoConLasCoordenadasDeOrigenYDestino() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PedidoResponseDTO response = service.crear(solicitudDeCreacion(),
                new Geocodificacion(Optional.of(new Coordenadas(-33.4, -70.6))),
                new Geocodificacion(Optional.of(new Coordenadas(-33.5, -70.7))));

        assertThat(response.latitudOrigen()).isEqualTo(-33.4);
        assertThat(response.longitudOrigen()).isEqualTo(-70.6);
        assertThat(response.latitudDestino()).isEqualTo(-33.5);
        assertThat(response.longitudDestino()).isEqualTo(-70.7);
    }

    @Test
    void creaPedidoSinCoordenadasSiLaGeocodificacionNoEncuentraNada() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PedidoResponseDTO response = service.crear(solicitudDeCreacion(), SIN_COORDENADAS, SIN_COORDENADAS);

        assertThat(response.id()).isNull();
        assertThat(response.latitudOrigen()).isNull();
        assertThat(response.longitudOrigen()).isNull();
        assertThat(response.latitudDestino()).isNull();
        assertThat(response.longitudDestino()).isNull();
        verify(eventPublisher).publishEvent(any(PedidoCreadoEvent.class));
    }

    @Test
    void actualizarAplicaLasCoordenadasSoloALaDireccionQueCambio() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        Pedido pedido = pedidoEn(EstadoPedido.CREADO);
        pedido.setLatitudOrigen(-1.0);
        pedido.setLongitudOrigen(-2.0);
        when(pedidoRepository.findByIdForUpdate(pedido.getId())).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(pedido)).thenReturn(pedido);
        ActualizarPedidoDTO base = actualizacion();
        ActualizarPedidoDTO soloDestino = new ActualizarPedidoDTO(
                "Origen", base.direccionDestino(), base.destinatarioNombre(), base.destinatarioTelefono(),
                base.indicacionesEntrega(), base.detalles(), base.paquete(), null, null, null, null);

        service.actualizar(pedido.getId(), soloDestino, null,
                new Geocodificacion(Optional.of(new Coordenadas(-33.5, -70.7))));

        assertThat(pedido.getLatitudOrigen()).isEqualTo(-1.0);
        assertThat(pedido.getLongitudOrigen()).isEqualTo(-2.0);
        assertThat(pedido.getLatitudDestino()).isEqualTo(-33.5);
        assertThat(pedido.getLongitudDestino()).isEqualTo(-70.7);
    }

    @Test
    void actualizarDescartaLasCoordenadasSiLaDireccionCambioConcurrentemente() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        Pedido pedido = pedidoEn(EstadoPedido.CREADO);
        pedido.setLatitudOrigen(-1.0);
        pedido.setLongitudOrigen(-2.0);
        when(pedidoRepository.findByIdForUpdate(pedido.getId())).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(pedido)).thenReturn(pedido);
        ActualizarPedidoDTO base = actualizacion();
        ActualizarPedidoDTO origenDistinto = new ActualizarPedidoDTO(
                "Origen reasignado", "Destino", base.destinatarioNombre(), base.destinatarioTelefono(),
                base.indicacionesEntrega(), base.detalles(), base.paquete(), null, null, null, null);

        service.actualizar(pedido.getId(), origenDistinto, null, null);

        assertThat(pedido.getDireccionOrigen()).isEqualTo("Origen reasignado");
        assertThat(pedido.getLatitudOrigen()).isNull();
        assertThat(pedido.getLongitudOrigen()).isNull();
    }

    @Test
    void lanzaExcepcionSiPedidoNoExiste() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        UUID id = UUID.randomUUID();
        when(pedidoRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorId(id))
                .isInstanceOf(EntityNotFoundException.class);
    }

    private Pedido pedidoEn(EstadoPedido estado) {
        Pedido pedido = new Pedido();
        pedido.setId(UUID.randomUUID());
        pedido.setEstado(estado);
        pedido.setDireccionOrigen("Origen");
        pedido.setDireccionDestino("Destino");
        Paquete paquete = new Paquete();
        paquete.setPesoKg(BigDecimal.ONE);
        paquete.setTipo(TipoPaquete.CAJA);
        pedido.asignarPaquete(paquete);
        DetallePedido detalle = new DetallePedido();
        detalle.setDescripcion("Viejo");
        detalle.setCantidad(1);
        detalle.setValorDeclarado(BigDecimal.ONE);
        pedido.agregarDetalle(detalle);
        return pedido;
    }

    private ActualizarPedidoDTO actualizacion() {
        return new ActualizarPedidoDTO(
                "Nuevo origen",
                "Nuevo destino",
                "Luis Soto",
                "912345678",
                null,
                List.of(new DetallePedidoDTO("Nuevo", 2, BigDecimal.TEN)),
                new PaqueteDTO(BigDecimal.valueOf(3), BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.FRAGIL), null, null, null, null);
    }

    @Test
    void actualizaDireccionesDetallesYPaqueteDeUnPedidoCreado() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        Pedido pedido = pedidoEn(EstadoPedido.CREADO);
        when(pedidoRepository.findByIdForUpdate(pedido.getId())).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(pedido)).thenReturn(pedido);

        PedidoResponseDTO response = service.actualizar(pedido.getId(), actualizacion(), SIN_COORDENADAS, SIN_COORDENADAS);

        assertThat(response.direccionOrigen()).isEqualTo("Nuevo origen");
        assertThat(pedido.getDireccionDestino()).isEqualTo("Nuevo destino");
        assertThat(response.destinatarioNombre()).isEqualTo("Luis Soto");
        assertThat(pedido.getDestinatarioTelefono()).isEqualTo("912345678");
        assertThat(pedido.getIndicacionesEntrega()).isNull();
        assertThat(pedido.getDetalles()).hasSize(1);
        assertThat(pedido.getDetalles().get(0).getDescripcion()).isEqualTo("Nuevo");
        assertThat(pedido.getPaquete().getPesoKg()).isEqualByComparingTo("3");
        assertThat(pedido.getPaquete().getTipo()).isEqualTo(TipoPaquete.FRAGIL);
    }

    @Test
    void noActualizaUnPedidoQueYaNoEstaCreado() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        Pedido pedido = pedidoEn(EstadoPedido.DESPACHADO);
        when(pedidoRepository.findByIdForUpdate(pedido.getId())).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.actualizar(pedido.getId(), actualizacion(), SIN_COORDENADAS, SIN_COORDENADAS))
                .isInstanceOf(OperacionNoPermitidaException.class);

        verify(pedidoRepository, never()).save(any());
    }

    @Test
    void actualizarLanzaExcepcionSiElPedidoNoExiste() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        UUID id = UUID.randomUUID();
        when(pedidoRepository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.actualizar(id, actualizacion(), SIN_COORDENADAS, SIN_COORDENADAS))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoPedido.class, names = {"CREADO", "CANCELADO"})
    void eliminaUnPedidoSinEnvioAsociado(EstadoPedido estado) {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        Pedido pedido = pedidoEn(estado);
        when(pedidoRepository.findByIdForUpdate(pedido.getId())).thenReturn(Optional.of(pedido));

        service.eliminar(pedido.getId());

        verify(pedidoRepository).delete(pedido);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoPedido.class, names = {"DESPACHADO", "ENTREGADO"})
    void noEliminaUnPedidoConEnvioEnCurso(EstadoPedido estado) {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        Pedido pedido = pedidoEn(estado);
        when(pedidoRepository.findByIdForUpdate(pedido.getId())).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.eliminar(pedido.getId()))
                .isInstanceOf(OperacionNoPermitidaException.class)
                .hasMessageContaining(estado.name());

        verify(pedidoRepository, never()).delete(any(Pedido.class));
    }

    @Test
    void eliminarLanzaExcepcionSiElPedidoNoExiste() {
        PedidoService service = new PedidoService(pedidoRepository, eventPublisher);
        UUID id = UUID.randomUUID();
        when(pedidoRepository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.eliminar(id)).isInstanceOf(EntityNotFoundException.class);
    }
}
