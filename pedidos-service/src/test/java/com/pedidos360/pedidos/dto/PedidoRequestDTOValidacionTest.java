package com.pedidos360.pedidos.dto;

import com.pedidos360.pedidos.model.TipoPaquete;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class PedidoRequestDTOValidacionTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private PedidoRequestDTO request(String nombre, String telefono, String indicaciones) {
        return new PedidoRequestDTO(UUID.randomUUID(), "Origen", "Destino", nombre, telefono, indicaciones,
                List.of(new DetallePedidoDTO("Notebook", 1, BigDecimal.TEN)),
                new PaqueteDTO(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.CAJA), null, null, null, null);
    }

    private Set<String> camposInvalidos(PedidoRequestDTO request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"+56 9 1234 5678", "+56912345678", "912345678", "9 1234 5678"})
    void aceptaTelefonosMovilesChilenos(String telefono) {
        assertThat(camposInvalidos(request("Ana Perez", telefono, null))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "+56 2 1234 5678", "812345678", "telefono"})
    void rechazaTelefonosInvalidos(String telefono) {
        assertThat(camposInvalidos(request("Ana Perez", telefono, null))).containsExactly("destinatarioTelefono");
    }

    @Test
    void exigeNombreYTelefono() {
        assertThat(camposInvalidos(request(" ", null, null)))
                .containsExactlyInAnyOrder("destinatarioNombre", "destinatarioTelefono");
    }

    @Test
    void rechazaNombreMayorA100Caracteres() {
        assertThat(camposInvalidos(request("a".repeat(101), "912345678", null))).containsExactly("destinatarioNombre");
    }

    @Test
    void rechazaIndicacionesMayoresA200Caracteres() {
        assertThat(camposInvalidos(request("Ana", "912345678", "a".repeat(201)))).containsExactly("indicacionesEntrega");
        assertThat(camposInvalidos(request("Ana", "912345678", "a".repeat(200)))).isEmpty();
    }

    @Test
    void actualizarAplicaLasMismasReglas() {
        ActualizarPedidoDTO actualizar = new ActualizarPedidoDTO("O", "D", "Ana", "12345", null,
                List.of(new DetallePedidoDTO("N", 1, BigDecimal.TEN)),
                new PaqueteDTO(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.CAJA), null, null, null, null);

        assertThat(validator.validate(actualizar)).hasSize(1);
    }

    @Test
    void rechazaCoordenadasFueraDeRango() {
        PedidoRequestDTO fueraDeRango = new PedidoRequestDTO(UUID.randomUUID(), "Origen", "Destino", "Ana", "912345678", null,
                List.of(new DetallePedidoDTO("Notebook", 1, BigDecimal.TEN)),
                new PaqueteDTO(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, TipoPaquete.CAJA),
                -91.0, 181.0, 90.0, -180.0);

        assertThat(camposInvalidos(fueraDeRango)).containsExactlyInAnyOrder("latitudOrigen", "longitudOrigen");
    }
}
