package com.faber.api.base.telemetry.rest;

import com.faber.core.exception.BuzzException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApiActivityRangeTest {
    @Test
    void acceptsFiftyThreeWeeksForQueriesAndRetainsTheRebuildLimit() {
        LocalDate end = LocalDate.of(2026, 1, 4);
        var range = new ApiActivityController.Range(end.minusWeeks(53).plusDays(1), end);

        assertDoesNotThrow(() -> range.validate(2));
        assertThrows(BuzzException.class, () -> range.validate(1));
    }

    @Test
    void enforcesTheInclusiveTwoYearLimit() {
        LocalDate end = LocalDate.of(2024, 2, 29);
        LocalDate boundary = end.minusYears(2);

        assertDoesNotThrow(() -> new ApiActivityController.Range(boundary.plusDays(1), end).validate(2));
        assertThrows(BuzzException.class, () -> new ApiActivityController.Range(boundary, end).validate(2));
    }
}
