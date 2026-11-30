package com.pedidos360.usuarios.dto;

import com.pedidos360.usuarios.model.Rol;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CrearUsuarioEntraRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @ParameterizedTest
    @ValueSource(strings = {"ana", "a", "ana.soto", "ana-soto_2", "A1"})
    void aceptaAliasValidos(String alias) {
        assertThat(validator.validate(new CrearUsuarioEntraRequest("Ana", alias, Rol.CLIENTE))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ana.", "ana-", ".ana", "-ana", "con espacio", "ana@x", ""})
    void rechazaAliasQueTerminanOEmpiezanConSimboloOTienenCaracteresInvalidos(String alias) {
        assertThat(validator.validate(new CrearUsuarioEntraRequest("Ana", alias, Rol.CLIENTE))).isNotEmpty();
    }
}
