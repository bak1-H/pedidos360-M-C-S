package com.pedidos360.usuarios.graph;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties(GraphProperties.class)
public class GraphConfig {

    @Bean
    public Clock reloj() {
        return Clock.systemUTC();
    }
}
