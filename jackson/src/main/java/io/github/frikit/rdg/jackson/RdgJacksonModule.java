/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.jackson;

import io.github.frikit.rdg.generator.schema.Schema;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JacksonSerializable;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Jackson 3 ({@code tools.jackson}) module for random-data-generator types: it serializes a {@link Schema} as
 * the JSON Schema document of {@link Schema#toJsonSchema()}.
 *
 * <p>The document is written whole, whatever inclusion rule the mapper has: a rule such as
 * {@code JsonInclude.Include.NON_EMPTY} or {@code NON_NULL} applies to the mapper's other values and drops no
 * member of a schema. A mapper with {@code SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS} writes the members
 * of each object of the document in key order.
 *
 * <p>The module writes and does not read: it has no deserializer, and {@code mapper.readValue(json,
 * Schema.class)} fails. The JSON Schema describes the shape of a row, the names and the JSON types of its
 * fields, and carries neither the providers nor the configuration of the {@code Schema}, so it is not a way
 * to save a {@code Schema} and load it again: a schema built from the written document generates
 * other values for the same seed. To repeat the data, keep the code that builds the
 * {@code Schema} and its seed.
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
            write(value.toJsonSchema(), gen, ctxt);
        }

        /**
         * Writes one node of the document with every member it has. The mapper's own map serializer would
         * apply the mapper's inclusion rules to the members, and a rule such as {@code NON_EMPTY} drops the
         * {@code {}} of an unconstrained property, which the document still lists under {@code required}.
         *
         * <p>Every container is written here, whatever container holds it, so that no object of the document
         * reaches the mapper: a {@code Map} is an object, and an {@code Iterable} and an array of objects are
         * arrays, as they are for core. Core copies the maps and the iterables of a provider's metadata and
         * keeps an array as it is, with every kind of collection that it holds. The mapper writes the values
         * that hold no other value, which includes an array of primitives and a {@code Path}, and a Jackson
         * tree, which writes itself under no inclusion rule.
         */
        private static void write(@Nullable Object node, JsonGenerator gen, SerializationContext ctxt) {
            if (node instanceof Map<?, ?> object) {
                Map<?, ?> members = ctxt.isEnabled(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                        ? new TreeMap<Object, Object>(object)
                        : object;
                gen.writeStartObject();
                for (Map.Entry<?, ?> member : members.entrySet()) {
                    gen.writeName(member.getKey().toString());
                    write(member.getValue(), gen, ctxt);
                }
                gen.writeEndObject();
            } else if (node instanceof JacksonSerializable || node instanceof Path) {
                // Both are iterable and neither is a list of its members: a Jackson tree writes itself, whole,
                // and a path, which iterates over its own names without end, is one string for the mapper.
                ctxt.writeValue(gen, node);
            } else if (node instanceof Iterable<?> array) {
                gen.writeStartArray();
                for (Object item : array) {
                    write(item, gen, ctxt);
                }
                gen.writeEndArray();
            } else if (node instanceof Object[] array) {
                write(Arrays.asList(array), gen, ctxt);
            } else {
                ctxt.writeValue(gen, node);
            }
        }
    }
}
