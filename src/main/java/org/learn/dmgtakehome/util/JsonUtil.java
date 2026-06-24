package org.learn.dmgtakehome.util;

import lombok.experimental.UtilityClass;
import org.learn.dmgtakehome.common.error.ApiException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/** Minimal JSON helper for persisting flat variable maps. Uses Jackson 3 (tools.jackson). */
@UtilityClass
public class JsonUtil {

    private final JsonMapper MAPPER = JsonMapper.builder().build();
    private final TypeReference<Map<String, String>> STRING_MAP = new TypeReference<>() {
    };

    public String toJson(Map<String, String> map) {
        return MAPPER.writeValueAsString(map == null ? Map.of() : map);
    }

    public Map<String, String> toStringMap(String json) {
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
