package com.assignment.shortener.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

/**
 * Provides the shared {@link ObjectMapper} bean. Deliberately a separate
 * class from WebConfig (see WebConfig's Javadoc) so there is no
 * same-class @Bean-to-@Bean method call anywhere in the app, which is
 * what would otherwise require CGLIB @Configuration enhancement.
 */
@Component
public class JacksonConfig {

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.registerModule(new InstantJacksonModule());
        return mapper;
    }
}
