/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.jackson;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.frikit.rdg.generator.schema.Schema;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Jackson 3 ({@code tools.jackson}) module for random-data-generator types: it serializes a {@link Schema} as
 * the JSON Schema document of {@link Schema#toJsonSchema()}.
 *
 * <p>The document is written whole, whatever inclusion rule the mapper has: a rule such as
 * {@code JsonInclude.Include.NON_EMPTY} or {@code NON_NULL}, set as the default or for a type, and the tree
 * settings {@code SerializationFeature.WRITE_EMPTY_JSON_ARRAYS} and {@code JsonNodeFeature.WRITE_NULL_PROPERTIES}
 * apply to the mapper's other values and drop no member of a schema, whatever holds it in a provider's metadata:
 * a {@code Map}, a collection, an array, an {@code Optional}, a record, a bean or a Jackson tree. The module
 * writes the document with a mapper of its own that has Jackson's defaults, so the serializers, modules and
 * other settings of the mapper do not apply inside it either: a value in the metadata is written as a mapper
 * with Jackson's defaults writes it. Only {@code SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS} is followed: a
 * mapper with it writes the members of each map of the document in key order. The document goes to the
 * mapper's generator, so the output format and the generator's settings, such as indentation, are the
 * mapper's.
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

        /**
         * Writes the document of {@link Schema#toJsonSchema()} through a mapper of its own instead of the mapper
         * that serializes the {@code Schema}. Every serializer of a mapper reads the mapper's inclusion rules,
         * also the serializer of a value that holds the document's objects, such as a {@code Map}, an
         * {@code Optional}, a record, a bean or a Jackson tree, and a rule such as {@code NON_EMPTY} drops the
         * {@code {}} of an unconstrained property, which the document still lists under {@code required}. The
         * mapper of the document has Jackson's defaults and includes every value, so no rule of the mapper that
         * serializes the {@code Schema} applies to anything inside the document, whatever holds it; only the order
         * of map entries follows that mapper. The document is written to the generator of that mapper, so its
         * output format and the settings of its generator apply.
         */
        @Override
        public void serialize(Schema value, JsonGenerator gen, SerializationContext ctxt) {
            JsonMapper mapper = ctxt.isEnabled(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    ? DocumentMappers.ORDERED_BY_KEY
                    : DocumentMappers.IN_ORDER;
            mapper.writeValue(gen, value.toJsonSchema());
        }
    }

    /** The mappers that write a schema document, created when the first schema is written. */
    private static final class DocumentMappers {

        static final JsonMapper IN_ORDER = documentMapper(false);
        static final JsonMapper ORDERED_BY_KEY = documentMapper(true);

        private DocumentMappers() {}

        private static JsonMapper documentMapper(boolean orderedByKey) {
            return JsonMapper.builder()
                    .changeDefaultPropertyInclusion(ignored ->
                            JsonInclude.Value.construct(JsonInclude.Include.ALWAYS, JsonInclude.Include.ALWAYS))
                    .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, orderedByKey)
                    // The generator belongs to the mapper that writes the Schema, which flushes it when it is done.
                    .disable(SerializationFeature.FLUSH_AFTER_WRITE_VALUE)
                    .addModule(new RdgJacksonModule())
                    .build();
        }
    }
}
