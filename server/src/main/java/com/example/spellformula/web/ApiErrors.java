package com.example.spellformula.web;

import com.example.spellformula.format.FormulaFormatException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Turns failures into {"error": "summary", "problems": ["each problem", ...]} with a fitting status.
 * problems is empty when the summary says it all.
 */
@RestControllerAdvice(assignableTypes = ApiController.class)
public class ApiErrors {

    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    /** The body of every error response. problems lists each problem, when there are several. */
    public record ErrorBody(String error, List<String> problems) {}

    @ExceptionHandler(FormulaFormatException.class)
    public ResponseEntity<ErrorBody> badFormula(FormulaFormatException e) {
        return ResponseEntity.badRequest().body(new ErrorBody(e.summary(), e.problems()));
    }

    /** The simulator's and the store's own refusals: crossing lines, bad names, unknown settings. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorBody> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(new ErrorBody(e.getMessage(), List.of()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorBody> unreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body(new ErrorBody("Bad request: " + e.getMostSpecificCause().getMessage(), List.of()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorBody> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(new ErrorBody(e.getReason(), List.of()));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorBody> unexpected(RuntimeException e) {
        LOG.error("Request failed", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorBody("Server error: " + e, List.of()));
    }
}
