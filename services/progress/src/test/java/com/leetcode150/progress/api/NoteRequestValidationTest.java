package com.leetcode150.progress.api;

import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P4b AC7 unit coverage: the {@link NoteRequest} constraints are the
 * API-side twin of the {@code progress.note} CHECK
 * ({@code char_length(body) BETWEEN 1 AND 4000}) — blank/oversized bodies
 * must fail validation (the controller maps violations to 400).
 */
class NoteRequestValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    private Set<ConstraintViolation<NoteRequest>> validate(String body) {
        return validator.validate(new NoteRequest(body));
    }

    @Test
    void aNormalBodyIsValid() {
        assertEquals(0, validate("Remember: two pointers, sorted input.").size());
    }

    @Test
    void aBodyOfExactly4000CharactersIsTheUpperBoundary() {
        assertEquals(0, validate("x".repeat(4000)).size());
    }

    @Test
    void nullAndBlankBodiesAreRejected() {
        assertTrue(validate(null).stream().anyMatch(v -> v.getPropertyPath().toString().equals("body")));
        assertTrue(validate("").stream().anyMatch(v -> v.getPropertyPath().toString().equals("body")));
        assertTrue(validate("   ").stream().anyMatch(v -> v.getPropertyPath().toString().equals("body")));
    }

    @Test
    void aBodyOver4000CharactersIsRejected() {
        assertTrue(validate("x".repeat(4001)).stream()
                .anyMatch(v -> v.getPropertyPath().toString().equals("body")));
    }
}
