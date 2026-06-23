package org.learn.dmgtakehome.common.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Application exception carrying a stable error code and HTTP status. */
@Getter
public class ApiException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public ApiException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public static ApiException notFound(String message) {
        return new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, message);
    }

    public static ApiException badRequest(String message) {
        return new ApiException("VALIDATION_ERROR", HttpStatus.BAD_REQUEST, message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException("FORBIDDEN", HttpStatus.FORBIDDEN, message);
    }

    public static ApiException conflict(String message) {
        return new ApiException("CONFLICT", HttpStatus.CONFLICT, message);
    }

    public static ApiException unprocessable(String message) {
        return new ApiException("BUSINESS_RULE", HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
