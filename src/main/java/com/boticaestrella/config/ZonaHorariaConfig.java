package com.boticaestrella.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ZonaHorariaConfig {

    @Bean
    public Clock relojNegocio() {
        return Clock.system(ZoneId.of("America/Lima"));
    }
}
