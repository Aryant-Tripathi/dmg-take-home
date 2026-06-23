package org.learn.dmgtakehome.common;

import org.learn.dmgtakehome.common.error.ApiException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/** Minimal JSON helper for persisting flat variable maps. Uses Jackson 3 (tools.jackson). */
public final class JsonUtil {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> STRING_MAP = new TypeReference<>() {
    };

    private JsonUtil() {
    }

    public static String toJson(Map<String, String> map) {
        return MAPPER.writeValueAsString(map == null ? Map.of() : map);
    }

    public static Map<String, String> toStringMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, STRING_MAP);
        } catch (Exception ex) {
            throw ApiException.badRequest("Invalid variables JSON: " + ex.getMessage());
        }
    }
}
