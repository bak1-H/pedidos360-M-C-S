package com.pedidos360.pedidos.service;

import com.pedidos360.pedidos.dto.ActualizarPedidoDTO;
import com.pedidos360.pedidos.dto.DetallePedidoDTO;
import com.pedidos360.pedidos.dto.PaqueteDTO;
import com.pedidos360.pedidos.dto.PedidoRequestDTO;
import com.pedidos360.pedidos.geocoding.Coordenadas;
import com.pedidos360.pedidos.geocoding.GeocodificadorNominatim;
import com.pedidos360.pedidos.model.Pedido;
import com.pedidos360.pedidos.model.TipoPaquete;
import com.pedidos360.pedidos.repository.PedidoRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PedidoGeocodificadoServiceTest {

    @Mock
    private PedidoService pedidoService;

    @Mock
    private PedidoRepository pedidoRepository;

    @Mock
    private GeocodificadorNominatim geocodificador;

    private PedidoGeocodificadoService service() {
        return new PedidoGeocodificadoService(pedidoService, pedidoRepository, geocodificador);
    }

    private PaqueteDTO paquete() {
        return new PaqueteDTO(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.CAJA);
    }

    private List<DetallePedidoDTO> detalles() {
        return List.of(new DetallePedidoDTO("Notebook", 1, BigDecimal.TEN));
    }

    private Pedido pedidoGuardado() {
        Pedido pedido = new Pedido();
        pedido.setId(UUID.randomUUID());
        pedido.setDireccionOrigen("Origen");
        pedido.setDireccionDestino("Destino");
        return pedido;
    }

    @Test
    void crearGuardaConCoordenadasVaciasSiElGeocodificadorNoEncuentraNada() {
        when(geocodificador.buscar(any())).thenReturn(Optional.empty());
        PedidoRequestDTO request = new PedidoRequestDTO(
                UUID.randomUUID(), "Origen", "Destino", "Ana", "912345678", null, detalles(), paquete(), null, null, null, null);

        service().crear(request);

        ArgumentCaptor<Geocodificacion> origen = ArgumentCaptor.forClass(Geocodificacion.class);
        ArgumentCaptor<Geocodificacion> destino = ArgumentCaptor.forClass(Geocodificacion.class);
        verify(pedidoService).crear(any(), origen.capture(), destino.capture());
        assertThat(origen.getValue().coordenadas()).isEmpty();
        assertThat(destino.getValue().coordenadas()).isEmpty();
    }

    @Test
    void actualizarSinCambiarDireccionesNoInvocaAlGeocodificador() {
        Pedido pedido = pedidoGuardado();
        when(pedidoRepository.findById(pedido.getId())).thenReturn(Optional.of(pedido));
        ActualizarPedidoDTO request = new ActualizarPedidoDTO(
                "Origen", "Destino", "Ana", "912345678", null, detalles(), paquete(), null, null, null, null);

        service().actualizar(pedido.getId(), request);

        verifyNoInteractions(geocodificador);
        verify(pedidoService).actualizar(pedido.getId(), request, null, null);
    }

    @Test
    void actualizarGeocodificaSoloLaDireccionQueCambio() {
        Pedido pedido = pedidoGuardado();
        when(pedidoRepository.findById(pedido.getId())).thenReturn(Optional.of(pedido));
        when(geocodificador.buscar("Nuevo destino")).thenReturn(Optional.of(new Coordenadas(-33.5, -70.7)));
        ActualizarPedidoDTO request = new ActualizarPedidoDTO(
                "Origen", "Nuevo destino", "Ana", "912345678", null, detalles(), paquete(), null, null, null, null);

        service().actualizar(pedido.getId(), request);

        verify(geocodificador).buscar("Nuevo destino");
        verifyNoMoreInteractions(geocodificador);
        verify(pedidoService).actualizar(pedido.getId(), request, null,
                new Geocodificacion(Optional.of(new Coordenadas(-33.5, -70.7))));
    }

    @Test
    void actualizarLanzaExcepcionSiElPedidoNoExisteYNoGeocodifica() {
        UUID id = UUID.randomUUID();
        when(pedidoRepository.findById(id)).thenReturn(Optional.empty());
        ActualizarPedidoDTO request = new ActualizarPedidoDTO(
                "Origen", "Destino", "Ana", "912345678", null, detalles(), paquete(), null, null, null, null);

        assertThatThrownBy(() -> service().actualizar(id, request)).isInstanceOf(EntityNotFoundException.class);

        verifyNoInteractions(geocodificador);
        verify(pedidoService, never()).actualizar(any(), any(), any(), any());
    }

    @Test
    void crearUsaLasCoordenadasEntregadasSinInvocarAlGeocodificador() {
        PedidoRequestDTO request = new PedidoRequestDTO(
                UUID.randomUUID(), "Origen", "Destino", "Ana", "912345678", null, detalles(), paquete(),
                -33.4, -70.6, -33.5, -70.7);

        service().crear(request);

        verifyNoInteractions(geocodificador);
        verify(pedidoService).crear(request,
                new Geocodificacion(Optional.of(new Coordenadas(-33.4, -70.6))),
                new Geocodificacion(Optional.of(new Coordenadas(-33.5, -70.7))));
    }

    @Test
    void crearGeocodificaElPuntoCuyoParDeCoordenadasEstaIncompleto() {
        when(geocodificador.buscar("Destino")).thenReturn(Optional.of(new Coordenadas(-33.9, -70.9)));
        PedidoRequestDTO request = new PedidoRequestDTO(
                UUID.randomUUID(), "Origen", "Destino", "Ana", "912345678", null, detalles(), paquete(),
                -33.4, -70.6, -33.5, null);

        service().crear(request);

        verify(geocodificador).buscar("Destino");
        verifyNoMoreInteractions(geocodificador);
        verify(pedidoService).crear(request,
                new Geocodificacion(Optional.of(new Coordenadas(-33.4, -70.6))),
                new Geocodificacion(Optional.of(new Coordenadas(-33.9, -70.9))));
    }

    @Test
    void actualizarIgnoraLasCoordenadasEntregadasSiLaDireccionNoCambio() {
        Pedido pedido = pedidoGuardado();
        when(pedidoRepository.findById(pedido.getId())).thenReturn(Optional.of(pedido));
        ActualizarPedidoDTO request = new ActualizarPedidoDTO(
                "Origen", "Nuevo destino", "Ana", "912345678", null, detalles(), paquete(),
                -33.4, -70.6, -33.5, -70.7);

        service().actualizar(pedido.getId(), request);

        verifyNoInteractions(geocodificador);
        verify(pedidoService).actualizar(pedido.getId(), request, null,
                new Geocodificacion(Optional.of(new Coordenadas(-33.5, -70.7))));
    }
}
