package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class DataProcessingHandlerTest {

    private final DataProcessingHandler handler = new DataProcessingHandler();

    @Test
    void computesStatistics() throws InterruptedException {
        Map<String, Object> result = handler.execute(
                new JobContext(UUID.randomUUID(), Map.of("numbers", List.of(4, 8, 15, 16, 23, 42)), 1));

        assertThat(result.get("count")).isEqualTo(6);
        assertThat((double) result.get("sum")).isEqualTo(108.0);
        assertThat((double) result.get("min")).isEqualTo(4.0);
        assertThat((double) result.get("max")).isEqualTo(42.0);
        assertThat((double) result.get("mean")).isEqualTo(18.0);
        assertThat((double) result.get("median")).isEqualTo(15.5);
        assertThat((double) result.get("standardDeviation")).isCloseTo(12.31, within(0.01));
    }

    @Test
    void medianOfOddCount() throws InterruptedException {
        Map<String, Object> result = handler.execute(
                new JobContext(UUID.randomUUID(), Map.of("numbers", List.of(9, 1, 5)), 1));
        assertThat((double) result.get("median")).isEqualTo(5.0);
    }

    @Test
    void rejectsMissingOrBadNumbers() {
        assertThatThrownBy(() -> handler.validate(Map.of()))
                .isInstanceOf(InvalidJobPayloadException.class);
        assertThatThrownBy(() -> handler.validate(Map.of("numbers", List.of())))
                .isInstanceOf(InvalidJobPayloadException.class);
        assertThatThrownBy(() -> handler.validate(Map.of("numbers", List.of(1, "two"))))
                .isInstanceOf(InvalidJobPayloadException.class)
                .hasMessageContaining("only numbers");
    }
}
