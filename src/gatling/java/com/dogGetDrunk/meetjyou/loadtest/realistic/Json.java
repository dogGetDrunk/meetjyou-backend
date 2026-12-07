package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Small JSON helpers for reading response bodies inside the scenario. */
final class Json {

    static final ObjectMapper MAPPER = new ObjectMapper();

    /** A post row of a list page; {@code authorUuid} is null for a party without a current host. */
    record PostRow(String postUuid, String partyUuid, String authorUuid, boolean authorHasImage) {
    }

    private Json() {
    }

    static JsonNode parse(String body) {
        if (body == null || body.isBlank()) {
            return MAPPER.missingNode();
        }
        try {
            return MAPPER.readTree(body);
        } catch (JsonProcessingException e) {
            return MAPPER.missingNode();
        }
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() ? value.asText() : null;
    }

    /** Rows of a page response ({@code content}) or of a section response ({@code applications}). */
    static List<JsonNode> rows(JsonNode root, String arrayField) {
        List<JsonNode> rows = new ArrayList<>();
        root.path(arrayField).forEach(rows::add);
        return rows;
    }

    static List<PostRow> postRows(String body) {
        List<PostRow> rows = new ArrayList<>();
        for (JsonNode row : rows(parse(body), "content")) {
            JsonNode author = row.path("author");
            boolean visible = author.isObject() && !author.path("isWithdrawn").asBoolean(false);
            rows.add(new PostRow(
                    text(row, "uuid"),
                    text(row, "partyUuid"),
                    author.isObject() ? text(author, "uuid") : null,
                    visible && author.path("hasProfileImage").asBoolean(false)));
        }
        return rows;
    }

    static String uuidArray(List<String> uuids) {
        return write(Map.of("uuid", uuids));
    }

    static String write(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
