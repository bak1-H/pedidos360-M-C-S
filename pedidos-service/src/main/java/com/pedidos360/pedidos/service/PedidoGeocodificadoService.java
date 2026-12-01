package com.pedidos360.pedidos.service;

import com.pedidos360.pedidos.dto.ActualizarPedidoDTO;
import com.pedidos360.pedidos.dto.PedidoRequestDTO;
import com.pedidos360.pedidos.dto.PedidoResponseDTO;
import com.pedidos360.pedidos.geocoding.GeocodificadorNominatim;
import com.pedidos360.pedidos.model.Pedido;
import com.pedidos360.pedidos.repository.PedidoRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

@Service
public class PedidoGeocodificadoService {

    private final PedidoService pedidoService;

    private final PedidoRepository pedidoRepository;

    private final GeocodificadorNominatim geocodificador;

    public PedidoGeocodificadoService(PedidoService pedidoService, PedidoRepository pedidoRepository,
                                      GeocodificadorNominatim geocodificador) {
        this.pedidoService = pedidoService;
        this.pedidoRepository = pedidoRepository;
        this.geocodificador = geocodificador;
    }

    public PedidoResponseDTO crear(PedidoRequestDTO request) {
        return pedidoService.crear(request,
                geocodificar(request.direccionOrigen()),
                geocodificar(request.direccionDestino()));
    }

    public PedidoResponseDTO actualizar(UUID id, ActualizarPedidoDTO request) {
        Pedido actual = pedidoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado: " + id));
        Geocodificacion origen = Objects.equals(actual.getDireccionOrigen(), request.direccionOrigen())
                ? null
                : geocodificar(request.direccionOrigen());
        Geocodificacion destino = Objects.equals(actual.getDireccionDestino(), request.direccionDestino())
                ? null
                : geocodificar(request.direccionDestino());
        return pedidoService.actualizar(id, request, origen, destino);
    }

    private Geocodificacion geocodificar(String direccion) {
        return new Geocodificacion(geocodificador.buscar(direccion));
    }
}
