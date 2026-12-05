/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.jackson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.commerce.OrderInfo;
import io.github.frikit.rdg.generator.datetime.ZoneOffsetGenerator;
import io.github.frikit.rdg.generator.schema.Field;
import io.github.frikit.rdg.generator.schema.OutputFormat;
import io.github.frikit.rdg.generator.schema.Schema;
import io.github.frikit.rdg.generator.schema.SchemaValueProvider;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("random-data-generator jackson integration")
class RdgJacksonTest {

    @Test
    @DisplayName("configure adds the module to the provided builder and returns that builder")
    void configure() {
        JsonMapper.Builder builder = JsonMapper.builder();

        assertSame(builder, RdgJackson.configure(builder));
        assertTrue(builder.build().registeredModules().stream().anyMatch(RdgJacksonModule.class::isInstance));
    }

    @Test
    @DisplayName("the module keeps its name, by which a mapper tells that it is registered")
    void moduleName() {
        assertEquals("random-data-generator-jackson", new RdgJacksonModule().getModuleName());
    }

    @Test
    @DisplayName("configure rejects null builder")
    void configureNull() {
        assertThrows(NullPointerException.class, () -> RdgJackson.configure((JsonMapper.Builder) null));
    }

    @Test
    @DisplayName("schema serialization uses Schema.toJsonSchema shape")
    void schemaSerialization() {
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("name", SchemaValueProvider.withSample(ctx -> "alice", "alice"));
        fields.put("age", SchemaValueProvider.withSample(ctx -> 42, 42));
        fields.put("active", SchemaValueProvider.withSample(ctx -> true, true));

        Schema schema = new Schema(fields);
        JsonMapper mapper = RdgJackson.newJsonMapper();
        JsonNode node = mapper.valueToTree(schema);

        assertEquals(
                "https://json-schema.org/draft/2020-12/schema",
                node.get("$schema").asString());
        assertEquals("object", node.get("type").asString());
        assertEquals("string", node.path("properties").path("name").path("type").asString());
        assertEquals("integer", node.path("properties").path("age").path("type").asString());
        assertEquals(
                "boolean", node.path("properties").path("active").path("type").asString());
    }

    @Test
    @DisplayName("schema written as JSON text is the same document as its tree")
    void schemaSerializationAsText() {
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("name", SchemaValueProvider.withSample(ctx -> "alice", "alice"));

        Schema schema = new Schema(fields);
        JsonMapper mapper = RdgJackson.newJsonMapper();
        JsonNode parsed = mapper.readTree(mapper.writeValueAsString(schema));

        assertEquals(mapper.valueToTree(schema), parsed);
        assertEquals(
                "string", parsed.path("properties").path("name").path("type").asString());
    }

    @Test
    @DisplayName("schema is written whole under every inclusion rule of the mapper")
    void schemaSerializationIgnoresTheInclusionRulesOfTheMapper() {
        Map<String, Object> nullableChoice = new LinkedHashMap<>();
        nullableChoice.put("enum", Arrays.asList("a", null));
        nullableChoice.put("default", null);
        nullableChoice.put("examples", List.of());
        nullableChoice.put("deprecated", false);
        nullableChoice.put("minLength", 0);
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        // A provider without metadata exports as {}, the JSON Schema that accepts every value.
        fields.put("free", ctx -> "real value");
        fields.put("choice", SchemaValueProvider.withJsonSchema(ctx -> "a", nullableChoice));
        Schema schema = new Schema(fields);
        JsonNode whole = RdgJackson.newJsonMapper().valueToTree(schema);
        assertEquals(
                Set.of("free", "choice"),
                Set.copyOf(whole.path("properties").propertyNames()),
                "the default mapper writes every property");
        assertTrue(whole.path("properties").path("choice").path("default").isNull());

        for (JsonInclude.Include inclusion : List.of(
                JsonInclude.Include.NON_NULL,
                JsonInclude.Include.NON_ABSENT,
                JsonInclude.Include.NON_EMPTY,
                JsonInclude.Include.NON_DEFAULT)) {
            JsonMapper mapper = RdgJackson.configure(JsonMapper.builder())
                    .changeDefaultPropertyInclusion(ignored -> JsonInclude.Value.construct(inclusion, inclusion))
                    .build();

            // A schema that lost a property still requires it and allows no other, so it rejects every row.
            assertEquals(whole, mapper.valueToTree(schema), inclusion + " as a tree");
            assertEquals(whole, mapper.readTree(mapper.writeValueAsString(schema)), inclusion + " as text");
        }
    }

    @Test
    @DisplayName("schema members inside a Java array are written whole under every inclusion rule")
    void schemaSerializationKeepsTheMembersOfSchemasInArrays() {
        Map<String, Object> alternative = new LinkedHashMap<>();
        alternative.put("properties", Map.of("extra", Map.of()));
        alternative.put("additionalProperties", false);
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        // An array is metadata that core keeps as it is; a list it copies.
        fields.put(
                "payload",
                SchemaValueProvider.withJsonSchema(
                        ctx -> Map.of("extra", 123), Map.of("anyOf", new Map<?, ?>[] {alternative})));
        Schema schema = new Schema(fields);
        JsonNode whole = RdgJackson.newJsonMapper().valueToTree(schema);
        assertEquals(
                "{\"properties\":{\"extra\":{}},\"additionalProperties\":false}",
                whole.path("properties").path("payload").path("anyOf").path(0).toString());

        JsonMapper nonEmpty = RdgJackson.configure(JsonMapper.builder())
                .changeDefaultPropertyInclusion(ignored ->
                        JsonInclude.Value.construct(JsonInclude.Include.NON_EMPTY, JsonInclude.Include.NON_EMPTY))
                .build();

        assertEquals(whole, nonEmpty.valueToTree(schema));
        assertEquals(whole, nonEmpty.readTree(nonEmpty.writeValueAsString(schema)));
    }

    @Test
    @DisplayName("schema members are written whole whatever containers hold them, nested in one another")
    void schemaSerializationKeepsTheMembersOfSchemasInNestedContainers() {
        Map<String, Object> alternative = new LinkedHashMap<>();
        alternative.put("properties", Map.of("extra", Map.of()));
        alternative.put("additionalProperties", false);
        String wholeAlternative = "{\"properties\":{\"extra\":{}},\"additionalProperties\":false}";
        Iterable<Object> iterable = () -> List.<Object>of(alternative).iterator();
        Map<String, Object> metadata = new LinkedHashMap<>();
        // Core keeps an array as it is, with everything in it: a set in a map in an array stays a set.
        metadata.put("allOf", new Object[] {Map.of("anyOf", Set.of(alternative))});
        metadata.put("oneOf", List.of(new Object[] {Set.of(alternative)}, new Object[][] {{iterable}}));
        // A Jackson tree is iterable and writes itself: an object node stays an object.
        JsonNode tree = RdgJackson.newJsonMapper().readTree("{\"a\":{},\"b\":[]}");
        metadata.put("enum", new Object[] {new int[] {1, 2}, List.of(), Map.of(), new Object[0], "", tree});
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("payload", SchemaValueProvider.withJsonSchema(ctx -> Map.of("extra", 123), metadata));
        Schema schema = new Schema(fields);

        JsonNode payload = RdgJackson.newJsonMapper()
                .valueToTree(schema)
                .path("properties")
                .path("payload");
        assertEquals(
                "[{\"anyOf\":[" + wholeAlternative + "]}]",
                payload.path("allOf").toString());
        assertEquals(
                "[[[" + wholeAlternative + "]],[[[" + wholeAlternative + "]]]]",
                payload.path("oneOf").toString());
        assertEquals(
                "[[1,2],[],{},[],\"\",{\"a\":{},\"b\":[]}]",
                payload.path("enum").toString());

        for (JsonInclude.Include inclusion :
                List.of(JsonInclude.Include.NON_EMPTY, JsonInclude.Include.NON_NULL, JsonInclude.Include.NON_DEFAULT)) {
            JsonMapper mapper = RdgJackson.configure(JsonMapper.builder())
                    .changeDefaultPropertyInclusion(ignored -> JsonInclude.Value.construct(inclusion, inclusion))
                    .build();

            assertEquals(
                    payload,
                    mapper.readTree(mapper.writeValueAsString(schema))
                            .path("properties")
                            .path("payload"),
                    "inclusion " + inclusion);
        }
    }

    @Test
    @DisplayName("a path inside a schema array is written as the mapper writes a path")
    void schemaSerializationKeepsAPathOneValue() {
        // A path is an Iterable of its own names, and the one name of a short path is that path again.
        Path path = Path.of("rows.json");
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("file", SchemaValueProvider.withJsonSchema(ctx -> "rows.json", Map.of("examples", new Object[] {path
        })));
        JsonMapper mapper = RdgJackson.newJsonMapper();

        assertEquals(
                mapper.valueToTree(path),
                mapper.valueToTree(new Schema(fields))
                        .path("properties")
                        .path("file")
                        .path("examples")
                        .path(0));
    }

    @Test
    @DisplayName("a written schema cannot be read back as a Schema: the module has no deserializer")
    void schemaIsWrittenAndNotRead() {
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("name", SchemaValueProvider.withSample(ctx -> "alice", "alice"));
        JsonMapper mapper = RdgJackson.newJsonMapper();
        String json = mapper.writeValueAsString(new Schema(fields));

        assertThrows(DatabindException.class, () -> mapper.readValue(json, Schema.class));
    }

    @Test
    @DisplayName("schema members are in key order where the mapper orders map entries")
    void schemaSerializationOrdersMembersWhereTheMapperOrdersMapEntries() {
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("zeta", SchemaValueProvider.withSample(ctx -> "z", "z"));
        fields.put("alpha", ctx -> "a");
        Schema schema = new Schema(fields);
        JsonMapper ordering = RdgJackson.configure(JsonMapper.builder())
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .build();

        assertEquals(
                "{\"$schema\":\"https://json-schema.org/draft/2020-12/schema\",\"additionalProperties\":false,"
                        + "\"properties\":{\"alpha\":{},\"zeta\":{\"type\":\"string\"}},"
                        + "\"required\":[\"zeta\",\"alpha\"],\"type\":\"object\"}",
                ordering.writeValueAsString(schema));
        assertEquals(
                "{\"$schema\":\"https://json-schema.org/draft/2020-12/schema\",\"type\":\"object\","
                        + "\"additionalProperties\":false,"
                        + "\"properties\":{\"zeta\":{\"type\":\"string\"},\"alpha\":{}},"
                        + "\"required\":[\"zeta\",\"alpha\"]}",
                RdgJackson.newJsonMapper().writeValueAsString(schema));
    }

    @Test
    @DisplayName("schemas and generated rows serialize composite records")
    void schemaAndRowsSerializeCompositeRecords() {
        GeneratorConfig config =
                GeneratorConfig.builder().locale(Locale.US).seed(42L).build();
        Field field = new Field(config);
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("company", field.bind("company.info"));
        fields.put("card", field.bind("finance.credit_card_info"));

        Schema schema = new Schema(config, fields);
        JsonMapper mapper = RdgJackson.newJsonMapper();

        JsonNode schemaNode = mapper.valueToTree(schema);
        assertEquals(
                "object",
                schemaNode.path("properties").path("company").path("type").asString());
        assertEquals(
                "object",
                schemaNode
                        .path("properties")
                        .path("company")
                        .path("properties")
                        .path("address")
                        .path("type")
                        .asString());
        assertEquals(
                "object",
                schemaNode.path("properties").path("card").path("type").asString());

        JsonNode rowNode = mapper.valueToTree(schema.nextRecord());
        assertTrue(rowNode.path("company").path("name").isString());
        assertTrue(rowNode.path("company").path("address").path("city").isString());
        assertTrue(rowNode.path("card").path("number").isString());
    }

    @Test
    @DisplayName("generated rows with java.time values serialize them as ISO-8601 text")
    void rowsWithJavaTimeValuesSerialize() {
        GeneratorConfig config =
                GeneratorConfig.builder().locale(Locale.US).seed(42L).build();
        Field field = new Field(config);
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("order", field.bind("commerce.order_info"));
        Map<String, Object> row = new Schema(config, fields).nextRecord();
        LocalDate orderedOn = ((OrderInfo) row.get("order")).orderedOn();

        JsonNode rowNode = RdgJackson.newJsonMapper().valueToTree(row);

        assertEquals(
                orderedOn.toString(), rowNode.path("order").path("orderedOn").asString());
    }

    @Test
    @DisplayName("a generated offset's ISO text has hh:mm, which Jackson's Date parser needs")
    void generatedOffsetsParseAsJacksonDates() {
        JsonMapper mapper = RdgJackson.newJsonMapper();
        ZoneOffsetGenerator offsets =
                new ZoneOffsetGenerator(GeneratorConfig.builder().seed(42L).build());
        LocalDateTime local = LocalDateTime.of(2020, 1, 1, 10, 15, 30);

        for (int i = 0; i < 500; i++) {
            OffsetDateTime value = local.atOffset(offsets.generate());
            String text = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value);
            assertTrue(text.matches("2020-01-01T10:15:30(Z|[+-]\\d{2}:\\d{2})"), text);
            assertEquals(
                    value.toInstant(),
                    mapper.readValue(mapper.writeValueAsString(text), Date.class)
                            .toInstant());
        }
        assertThrows(
                InvalidFormatException.class,
                () -> mapper.readValue("\"2020-01-01T10:15:30+07:17:55\"", Date.class),
                "the parser refuses seconds in an offset, so the loop above is a real check");
    }

    @Test
    @DisplayName("schema JSON with unpaired surrogates encodes as strict UTF-8 and reads back with U+FFFD")
    void schemaJsonWithUnpairedSurrogatesReadsBack() throws Exception {
        Map<String, SchemaValueProvider> fields = new LinkedHashMap<>();
        fields.put("high\uD800", ctx -> "a\uD800b");
        fields.put("low\uDC00", ctx -> "a\uDC00b");
        fields.put("reversed", ctx -> "\uDC00\uD800");
        fields.put("pair\uD83D\uDE00", ctx -> "a\uD83D\uDE00b");
        fields.put("nested", ctx -> Map.of("k\uDBFF", List.of("\uDC00", '\uD800')));
        Schema schema = new Schema(fields);
        JsonMapper mapper = RdgJackson.newJsonMapper();
        CharsetEncoder strict = StandardCharsets.UTF_8
                .newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteArrayOutputStream streamed = new ByteArrayOutputStream();
        schema.writeTo(streamed, OutputFormat.JSON, 1);

        List<JsonNode> rows = List.of(
                mapper.readTree(bytes(strict.encode(CharBuffer.wrap(schema.toJson(1)))))
                        .get(0),
                mapper.readTree(bytes(strict.encode(CharBuffer.wrap(schema.toJsonLines(1))))),
                mapper.readTree(streamed.toByteArray()).get(0));

        for (JsonNode row : rows) {
            assertEquals("a\uFFFDb", row.path("high\uFFFD").asString());
            assertEquals("a\uFFFDb", row.path("low\uFFFD").asString());
            assertEquals("\uFFFD\uFFFD", row.path("reversed").asString());
            assertEquals("a\uD83D\uDE00b", row.path("pair\uD83D\uDE00").asString());
            assertEquals("\uFFFD", row.path("nested").path("k\uFFFD").path(0).asString());
            assertEquals("\uFFFD", row.path("nested").path("k\uFFFD").path(1).asString());
        }
    }

    private static byte[] bytes(ByteBuffer buffer) {
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }

    @Test
    @DisplayName("schema serialization does not advance generated row sequence")
    void schemaSerializationDoesNotAdvanceGeneratedRows() {
        GeneratorConfig config =
                GeneratorConfig.builder().locale(Locale.US).seed(123L).build();
        Field fieldA = new Field(config);
        Field fieldB = new Field(config);
        Map<String, SchemaValueProvider> fieldsA = new LinkedHashMap<>();
        fieldsA.put("order", fieldA.bind("commerce.order_info"));
        fieldsA.put("payment", fieldA.bind("finance.payment_info"));
        Map<String, SchemaValueProvider> fieldsB = new LinkedHashMap<>();
        fieldsB.put("order", fieldB.bind("commerce.order_info"));
        fieldsB.put("payment", fieldB.bind("finance.payment_info"));

        Schema exported = new Schema(config, fieldsA);
        Schema untouched = new Schema(config, fieldsB);

        RdgJackson.newJsonMapper().valueToTree(exported);

        assertEquals(untouched.nextRecord(), exported.nextRecord());
    }
}
