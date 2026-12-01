package com.pedidos360.pedidos.geocoding;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeocodificadorNominatimTest {

    private static final String BASE = "https://nominatim.test";

    private MockRestServiceServer servidor;
    private RestClient restClient;
    private GeocodificadorNominatim geocodificador;

    @BeforeEach
    void preparar() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        servidor = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        geocodificador = new GeocodificadorNominatim(restClient, Duration.ZERO);
    }

    @Test
    void devuelveLasCoordenadasDelPrimerResultado() {
        servidor.expect(method(HttpMethod.GET))
                .andExpect(requestTo(org.hamcrest.Matchers.startsWith(BASE + "/search")))
                .andExpect(queryParam("format", "jsonv2"))
                .andExpect(queryParam("limit", "1"))
                .andExpect(queryParam("countrycodes", "cl"))
                .andExpect(queryParam("q", "Av.%20Siempre%20Viva%20123"))
                .andExpect(header("User-Agent", "Pedidos360/1.0 (proyecto academico)"))
                .andRespond(withSuccess("[{\"lat\":\"-33.4489\",\"lon\":\"-70.6693\",\"display_name\":\"x\"}]", MediaType.APPLICATION_JSON));

        assertThat(geocodificador.buscar("Av. Siempre Viva 123")).contains(new Coordenadas(-33.4489, -70.6693));
        servidor.verify();
    }

    @Test
    void devuelveVacioSiNoHayResultados() {
        servidor.expect(method(HttpMethod.GET)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(geocodificador.buscar("Ninguna parte")).isEmpty();
    }

    @Test
    void devuelveVacioSiElServidorResponde500() {
        servidor.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(geocodificador.buscar("Calle 1")).isEmpty();
    }

    @Test
    void devuelveVacioSiSeAgotaElTiempo() {
        servidor.expect(method(HttpMethod.GET)).andRespond(withException(new SocketTimeoutException("lento")));

        assertThat(geocodificador.buscar("Calle 1")).isEmpty();
    }

    @Test
    void devuelveVacioSiLaRespuestaNoSePuedeInterpretar() {
        servidor.expect(method(HttpMethod.GET))
                .andRespond(withSuccess("[{\"lat\":\"abc\",\"lon\":\"def\"}]", MediaType.APPLICATION_JSON));

        assertThat(geocodificador.buscar("Calle 1")).isEmpty();
    }

    @Test
    void codificaUnaSolaVezLosCaracteresReservadosDeLaDireccion() {
        servidor.expect(method(HttpMethod.GET))
                .andExpect(queryParam("q", "Av.%20Uno%20123%20%234%20%26%20Dos"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        geocodificador.buscar("Av. Uno 123 #4 & Dos");

        servidor.verify();
    }

    @Test
    void separaLasLlamadasConsecutivasPorElIntervaloMinimo() {
        servidor.expect(method(HttpMethod.GET)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        servidor.expect(method(HttpMethod.GET)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        GeocodificadorNominatim espaciado = new GeocodificadorNominatim(restClient, Duration.ofMillis(200));

        long inicio = System.nanoTime();
        espaciado.buscar("Calle 1");
        espaciado.buscar("Calle 2");

        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isGreaterThanOrEqualTo(Duration.ofMillis(200));
    }
}
