package com.pedidos360.pedidos.service;

import com.pedidos360.pedidos.geocoding.Coordenadas;

import java.util.Optional;

public record Geocodificacion(Optional<Coordenadas> coordenadas) {

    public Double latitud() {
        return coordenadas.map(Coordenadas::latitud).orElse(null);
    }

    public Double longitud() {
        return coordenadas.map(Coordenadas::longitud).orElse(null);
    }
}
