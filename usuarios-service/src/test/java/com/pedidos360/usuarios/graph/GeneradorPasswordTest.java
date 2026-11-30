package com.pedidos360.usuarios.graph;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GeneradorPasswordTest {

    @RepeatedTest(50)
    void cumpleLongitudYMezclaCategorias() {
        String password = GeneradorPassword.generar();

        assertThat(password).hasSize(GeneradorPassword.LONGITUD);
        assertThat(password).matches(".*[a-z].*").matches(".*[A-Z].*").matches(".*\\d.*").matches(".*[^A-Za-z0-9].*");
    }

    @Test
    void cadaLlamadaProduceUnaPasswordDistinta() {
        assertThat(GeneradorPassword.generar()).isNotEqualTo(GeneradorPassword.generar());
    }
}
