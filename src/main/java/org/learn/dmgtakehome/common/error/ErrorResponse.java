package org.learn.dmgtakehome.common.error;

import java.time.Instant;
import java.util.List;

/** Consistent error envelope returned by the API. */
public record ErrorResponse(
        String code,
        String message,
        List<String> details,
        String traceId,
        Instant timestamp
) {
    public static ErrorResponse of(String code, String message, List<String> details) {
        return new ErrorResponse(code, message, details, newTraceId(), Instant.now());
    }

    private static String newTraceId() {
        return java.util.UUID.randomUUID().toString().substring(0, 8);
    }
}
