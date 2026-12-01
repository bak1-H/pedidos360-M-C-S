package com.pedidos360.pedidos.geocoding;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

@Component
public class GeocodificadorNominatim {

    private static final Logger log = LoggerFactory.getLogger(GeocodificadorNominatim.class);

    private static final String USER_AGENT = "Pedidos360/1.0 (proyecto academico)";
    private static final int TIMEOUT_CONEXION_MS = 2000;
    private static final int TIMEOUT_LECTURA_MS = 3000;

    private final RestClient restClient;
    private final long intervaloMinimoNanos;
    private long proximoTurnoNanos;
    private boolean huboLlamada;

    @Autowired
    public GeocodificadorNominatim(
            @Value("${geocoding.nominatim-url:https://nominatim.openstreetmap.org}") String urlBase,
            @Value("${geocoding.intervalo-minimo:1s}") Duration intervaloMinimo) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(TIMEOUT_CONEXION_MS);
        fabrica.setReadTimeout(TIMEOUT_LECTURA_MS);
        this.restClient = RestClient.builder().requestFactory(fabrica).baseUrl(urlBase).build();
        this.intervaloMinimoNanos = intervaloMinimo.toNanos();
    }

    GeocodificadorNominatim(RestClient restClient, Duration intervaloMinimo) {
        this.restClient = restClient;
        this.intervaloMinimoNanos = intervaloMinimo.toNanos();
    }

    private synchronized long reservarTurno() {
        long ahora = System.nanoTime();
        long turno = huboLlamada ? Math.max(ahora, proximoTurnoNanos) : ahora;
        huboLlamada = true;
        proximoTurnoNanos = turno + intervaloMinimoNanos;
        return turno - ahora;
    }

    private void respetarIntervaloMinimo() {
        long espera = reservarTurno();
        if (espera > 0) {
            try {
                Thread.sleep(Duration.ofNanos(espera));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public Optional<Coordenadas> buscar(String direccion) {
        respetarIntervaloMinimo();
        try {
            List<Resultado> resultados = restClient.get()
                    .uri("/search?q={direccion}&format=jsonv2&limit=1&countrycodes=cl", direccion)
                    .header("User-Agent", USER_AGENT)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<Resultado>>() {
                    });
            if (resultados == null || resultados.isEmpty()) {
                return Optional.empty();
            }
            Resultado primero = resultados.get(0);
            return Optional.of(new Coordenadas(Double.parseDouble(primero.lat()), Double.parseDouble(primero.lon())));
        } catch (RuntimeException e) {
            log.warn("No se pudo geocodificar una direccion: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Resultado(String lat, String lon) {
    }
}
