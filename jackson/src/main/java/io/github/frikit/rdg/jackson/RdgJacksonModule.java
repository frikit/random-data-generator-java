/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.jackson;

import io.github.frikit.rdg.generator.schema.Schema;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Jackson 3 ({@code tools.jackson}) module for random-data-generator types: it serializes a {@link Schema} as
 * the JSON Schema document of {@link Schema#toJsonSchema()}.
 *
 * <p>Jackson 3 mappers are immutable, so the module is registered while a mapper is built, for
 * example with {@code JsonMapper.builder().addModule(new RdgJacksonModule()).build()} or
 * {@link RdgJackson#configure}. Spring Boot 4 registers every {@code JacksonModule} bean with
 * the {@code JsonMapper} it auto-configures, so a {@code RdgJacksonModule} bean is enough there.
 * It is not a Jackson 2 ({@code com.fasterxml.jackson.databind}) module and cannot be registered
 * with a Jackson 2 {@code ObjectMapper}.
 */
public final class RdgJacksonModule extends SimpleModule {

    /** Creates a module with serializers for random-data-generator public types. */
    public RdgJacksonModule() {
        super("random-data-generator-jackson");
        addSerializer(Schema.class, new SchemaSerializer());
    }

    private static final class SchemaSerializer extends StdSerializer<Schema> {

        private SchemaSerializer() {
            super(Schema.class);
        }

        @Override
        public void serialize(Schema value, JsonGenerator gen, SerializationContext ctxt) {
            ctxt.writeValue(gen, value.toJsonSchema());
        }
    }
}
