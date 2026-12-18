package io.cryotwin;

import jakarta.persistence.EntityExistsException;
import java.sql.SQLException;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
class ApiErrors {
    record Error(int status, String message) {}

    private static boolean isDuplicate(Exception ex) {
        if (ex instanceof EntityExistsException || ex instanceof DuplicateKeyException) return true;
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())) return true;
        }
        return false;
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Error> handle(Exception ex) {
        int status = 500;
        String message = "Unexpected server error";
        if (ex instanceof MethodArgumentNotValidException validation && validation.getFieldError() != null) {
            status = 400;
            var field = validation.getFieldError();
            message = field.getField() + " " + field.getDefaultMessage();
        } else if (ex instanceof IllegalArgumentException
                || ex instanceof org.springframework.beans.TypeMismatchException
                || ex instanceof org.springframework.http.converter.HttpMessageNotReadableException) {
            status = 400;
            message = ex instanceof IllegalArgumentException ? ex.getMessage() : "Invalid request value";
        } else if (isDuplicate(ex)) {
            status = 409;
            message = "A record already exists at this location";
        } else if (ex instanceof ErrorResponse response) {
            status = response.getStatusCode().value();
            message = response.getBody().getDetail();
        } else {
            LoggerFactory.getLogger(ApiErrors.class).error("Request failed", ex);
        }
        return ResponseEntity.status(status).body(new Error(status, message));
    }
}
