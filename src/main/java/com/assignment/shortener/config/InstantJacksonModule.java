package com.assignment.shortener.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;

import java.io.IOException;
import java.time.Instant;

/**
 * Registers ISO-8601 (de)serialization for {@link Instant}.
 *
 * Vanilla Jackson doesn't support java.time types out of the box --
 * normally you'd add the jackson-datatype-jsr310 module as a Maven
 * dependency and call {@code objectMapper.registerModule(new
 * JavaTimeModule())}. That artifact isn't available offline in this
 * build environment (see README's dependency table), so this is a
 * small, standard Jackson extension (a {@link SimpleModule} with a
 * serializer/deserializer pair) that does the same job for the one type
 * this project actually needs. If moved to an environment with Maven
 * Central access, this class becomes unnecessary -- swap it for the
 * real jackson-datatype-jsr310 dependency and delete this file.
 */
public final class InstantJacksonModule extends SimpleModule {

    public InstantJacksonModule() {
        super("InstantModule");
        addSerializer(Instant.class, new InstantSerializer());
        addDeserializer(Instant.class, new InstantDeserializer());
    }

    private static final class InstantSerializer extends JsonSerializer<Instant> {
        @Override
        public void serialize(Instant value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
            if (value == null) {
                gen.writeNull();
            } else {
                gen.writeString(value.toString());
            }
        }
    }

    private static final class InstantDeserializer extends JsonDeserializer<Instant> {
        @Override
        public Instant deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            String text = p.getValueAsString();
            return text == null || text.isBlank() ? null : Instant.parse(text);
        }
    }
}
