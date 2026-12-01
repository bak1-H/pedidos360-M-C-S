package com.pedidos360.pedidos.service;

import com.pedidos360.pedidos.dto.ActualizarPedidoDTO;
import com.pedidos360.pedidos.dto.PedidoRequestDTO;
import com.pedidos360.pedidos.dto.PedidoResponseDTO;
import com.pedidos360.pedidos.geocoding.Coordenadas;
import com.pedidos360.pedidos.geocoding.GeocodificadorNominatim;
import com.pedidos360.pedidos.model.Pedido;
import com.pedidos360.pedidos.repository.PedidoRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;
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
                resolver(request.direccionOrigen(), request.latitudOrigen(), request.longitudOrigen()),
                resolver(request.direccionDestino(), request.latitudDestino(), request.longitudDestino()));
    }

    public PedidoResponseDTO actualizar(UUID id, ActualizarPedidoDTO request) {
        Pedido actual = pedidoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado: " + id));
        Geocodificacion origen = Objects.equals(actual.getDireccionOrigen(), request.direccionOrigen())
                ? null
                : resolver(request.direccionOrigen(), request.latitudOrigen(), request.longitudOrigen());
        Geocodificacion destino = Objects.equals(actual.getDireccionDestino(), request.direccionDestino())
                ? null
                : resolver(request.direccionDestino(), request.latitudDestino(), request.longitudDestino());
        return pedidoService.actualizar(id, request, origen, destino);
    }

    private Geocodificacion resolver(String direccion, Double latitud, Double longitud) {
        if (latitud != null && longitud != null) {
            return new Geocodificacion(Optional.of(new Coordenadas(latitud, longitud)));
        }
        return geocodificar(direccion);
    }

    private Geocodificacion geocodificar(String direccion) {
        return new Geocodificacion(geocodificador.buscar(direccion));
    }
}
