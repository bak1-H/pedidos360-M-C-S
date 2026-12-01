package com.pedidos360.pedidos.service;

import com.pedidos360.pedidos.dto.ActualizarPedidoDTO;
import com.pedidos360.pedidos.dto.DetallePedidoDTO;
import com.pedidos360.pedidos.dto.PaqueteDTO;
import com.pedidos360.pedidos.dto.PedidoRequestDTO;
import com.pedidos360.pedidos.dto.PedidoResponseDTO;
import com.pedidos360.pedidos.model.DetallePedido;
import com.pedidos360.pedidos.model.EstadoPedido;
import com.pedidos360.pedidos.model.Paquete;
import com.pedidos360.pedidos.model.Pedido;
import com.pedidos360.pedidos.repository.PedidoRepository;
import com.pedidos360.pedidos.event.PedidoCreadoEvent;
import com.pedidos360.pedidos.event.PedidoEstadoCambiadoEvent;
import com.pedidos360.pedidos.exception.OperacionNoPermitidaException;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);

    private final PedidoRepository pedidoRepository;

    private final ApplicationEventPublisher eventPublisher;

    public PedidoService(PedidoRepository pedidoRepository, ApplicationEventPublisher eventPublisher) {
        this.pedidoRepository = pedidoRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public PedidoResponseDTO crear(PedidoRequestDTO request, Geocodificacion origen, Geocodificacion destino) {
        Pedido pedido = new Pedido();
        pedido.setClienteId(request.clienteId());
        pedido.setDireccionOrigen(request.direccionOrigen());
        pedido.setDireccionDestino(request.direccionDestino());
        aplicarCoordenadasOrigen(pedido, origen);
        aplicarCoordenadasDestino(pedido, destino);
        aplicarDestinatario(pedido, request.destinatarioNombre(), request.destinatarioTelefono(), request.indicacionesEntrega());

        agregarDetalles(pedido, request.detalles());

        Paquete paquete = new Paquete();
        aplicarPaquete(paquete, request.paquete());
        pedido.asignarPaquete(paquete);

        PedidoResponseDTO creado = PedidoResponseDTO.from(pedidoRepository.save(pedido));
        eventPublisher.publishEvent(new PedidoCreadoEvent(
                creado.id(), creado.clienteId(), creado.direccionDestino(), creado.fechaCreacion(), creado));
        return creado;
    }

    @Transactional
    public PedidoResponseDTO actualizar(UUID id, ActualizarPedidoDTO request, Geocodificacion origen, Geocodificacion destino) {
        Pedido pedido = pedidoRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado: " + id));
        if (pedido.getEstado() != EstadoPedido.CREADO) {
            throw new OperacionNoPermitidaException(
                    "Solo se puede editar un pedido en estado CREADO, estado actual: " + pedido.getEstado());
        }
        if (origen != null || !Objects.equals(pedido.getDireccionOrigen(), request.direccionOrigen())) {
            pedido.setDireccionOrigen(request.direccionOrigen());
            aplicarCoordenadasOrigen(pedido, origen);
        }
        if (destino != null || !Objects.equals(pedido.getDireccionDestino(), request.direccionDestino())) {
            pedido.setDireccionDestino(request.direccionDestino());
            aplicarCoordenadasDestino(pedido, destino);
        }
        aplicarDestinatario(pedido, request.destinatarioNombre(), request.destinatarioTelefono(), request.indicacionesEntrega());
        pedido.getDetalles().clear();
        agregarDetalles(pedido, request.detalles());
        aplicarPaquete(pedido.getPaquete(), request.paquete());
        return PedidoResponseDTO.from(pedidoRepository.save(pedido));
    }

    @Transactional
    public void eliminar(UUID id) {
        Pedido pedido = pedidoRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado: " + id));
        if (pedido.getEstado() != EstadoPedido.CREADO && pedido.getEstado() != EstadoPedido.CANCELADO) {
            throw new OperacionNoPermitidaException(
                    "Solo se puede eliminar un pedido en estado CREADO o CANCELADO, estado actual: " + pedido.getEstado());
        }
        pedidoRepository.delete(pedido);
    }

    private void aplicarCoordenadasOrigen(Pedido pedido, Geocodificacion geocodificacion) {
        pedido.setLatitudOrigen(geocodificacion == null ? null : geocodificacion.latitud());
        pedido.setLongitudOrigen(geocodificacion == null ? null : geocodificacion.longitud());
    }

    private void aplicarCoordenadasDestino(Pedido pedido, Geocodificacion geocodificacion) {
        pedido.setLatitudDestino(geocodificacion == null ? null : geocodificacion.latitud());
        pedido.setLongitudDestino(geocodificacion == null ? null : geocodificacion.longitud());
    }

    private void aplicarDestinatario(Pedido pedido, String nombre, String telefono, String indicaciones) {
        pedido.setDestinatarioNombre(nombre);
        pedido.setDestinatarioTelefono(telefono);
        pedido.setIndicacionesEntrega(indicaciones);
    }

    private void agregarDetalles(Pedido pedido, List<DetallePedidoDTO> detalles) {
        detalles.forEach(d -> {
            DetallePedido detalle = new DetallePedido();
            detalle.setDescripcion(d.descripcion());
            detalle.setCantidad(d.cantidad());
            detalle.setValorDeclarado(d.valorDeclarado());
            pedido.agregarDetalle(detalle);
        });
    }

    private void aplicarPaquete(Paquete paquete, PaqueteDTO datos) {
        paquete.setPesoKg(datos.pesoKg());
        paquete.setAlturaCm(datos.alturaCm());
        paquete.setAnchoCm(datos.anchoCm());
        paquete.setLargoCm(datos.largoCm());
        paquete.setTipo(datos.tipo());
    }

    @Transactional
    public void sincronizarConEnvioAsignado(UUID pedidoId, UUID envioId) {
        avanzar(pedidoId, EstadoPedido.DESPACHADO, envioId);
    }

    @Transactional
    public void sincronizarConEstadoDeEnvio(UUID pedidoId, String estadoEnvio) {
        estadoPedidoPara(estadoEnvio).ifPresent(destino -> avanzar(pedidoId, destino, null));
    }

    @Transactional
    public void sincronizarConEnvioEliminado(UUID pedidoId, UUID envioId) {
        Optional<Pedido> encontrado = pedidoRepository.findByIdForUpdate(pedidoId);
        if (encontrado.isEmpty()) {
            log.warn("Se ignora el evento de envio eliminado: no existe el pedido {}", pedidoId);
            return;
        }
        Pedido pedido = encontrado.get();
        UUID actual = pedido.getEnvioActualId();
        if (actual != null && !actual.equals(envioId)) {
            log.warn("Se ignora el evento de envio eliminado {}: el pedido {} ya tiene otro envio asociado", envioId, pedidoId);
            return;
        }
        pedido.setEnvioActualId(null);
        if (pedido.getEstado() == EstadoPedido.DESPACHADO) {
            pedido.setEstado(EstadoPedido.CREADO);
            pedidoRepository.save(pedido);
            eventPublisher.publishEvent(new PedidoEstadoCambiadoEvent(PedidoResponseDTO.from(pedido)));
        }
    }

    public static Optional<EstadoPedido> estadoPedidoPara(String estadoEnvio) {
        return switch (estadoEnvio) {
            case "EN_TRANSITO" -> Optional.of(EstadoPedido.DESPACHADO);
            case "ENTREGADO" -> Optional.of(EstadoPedido.ENTREGADO);
            default -> Optional.empty();
        };
    }

    private void avanzar(UUID pedidoId, EstadoPedido destino, UUID envioId) {
        Optional<Pedido> encontrado = pedidoRepository.findByIdForUpdate(pedidoId);
        if (encontrado.isEmpty()) {
            log.warn("Se ignora el evento de envio: no existe el pedido {}", pedidoId);
            return;
        }
        Pedido pedido = encontrado.get();
        boolean cambioEnvio = envioId != null && !envioId.equals(pedido.getEnvioActualId());
        if (cambioEnvio) {
            pedido.setEnvioActualId(envioId);
        }
        if (pedido.getEstado().puedeAvanzarA(destino)) {
            pedido.setEstado(destino);
            pedidoRepository.save(pedido);
            eventPublisher.publishEvent(new PedidoEstadoCambiadoEvent(PedidoResponseDTO.from(pedido)));
        }
    }

    @Transactional(readOnly = true)
    public PedidoResponseDTO buscarPorId(UUID id) {
        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Pedido no encontrado: " + id));
        return PedidoResponseDTO.from(pedido);
    }

    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> buscarPorCliente(UUID clienteId) {
        return pedidoRepository.findByClienteId(clienteId).stream()
                .map(PedidoResponseDTO::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> listarTodos() {
        return pedidoRepository.findAll().stream()
                .map(PedidoResponseDTO::from)
                .toList();
    }
}
