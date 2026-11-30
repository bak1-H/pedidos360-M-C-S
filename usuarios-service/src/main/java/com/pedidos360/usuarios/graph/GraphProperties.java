package com.pedidos360.usuarios.graph;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "graph")
public record GraphProperties(
        String tenantId,
        String clientId,
        String clientSecret,
        String userDomain,
        String apiClientId,
        String authorityUrl,
        String graphUrl,
        Long pausaReintentoMs) {

    private static final String AUTORIDAD_POR_DEFECTO = "https://login.microsoftonline.com";
    private static final String GRAPH_POR_DEFECTO = "https://graph.microsoft.com";
    private static final long PAUSA_POR_DEFECTO_MS = 1000;

    public GraphProperties {
        authorityUrl = vacio(authorityUrl) ? AUTORIDAD_POR_DEFECTO : authorityUrl;
        graphUrl = vacio(graphUrl) ? GRAPH_POR_DEFECTO : graphUrl;
        pausaReintentoMs = pausaReintentoMs == null ? PAUSA_POR_DEFECTO_MS : pausaReintentoMs;
    }

    @Override
    public String toString() {
        return "GraphProperties[tenantId=" + tenantId + ", clientId=" + clientId + ", clientSecret=****, userDomain="
                + userDomain + ", apiClientId=" + apiClientId + ", authorityUrl=" + authorityUrl
                + ", graphUrl=" + graphUrl + "]";
    }

    public boolean estaConfigurado() {
        return !vacio(tenantId) && !vacio(clientId) && !vacio(clientSecret)
                && !vacio(userDomain) && !vacio(apiClientId);
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }
}
