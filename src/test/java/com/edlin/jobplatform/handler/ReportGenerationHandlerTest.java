package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportGenerationHandlerTest {

    private final ReportGenerationHandler handler = new ReportGenerationHandler();

    @Test
    void generatesReport() throws InterruptedException {
        Map<String, Object> result = handler.execute(
                new JobContext(UUID.randomUUID(), Map.of("reportName", "Q3", "rows", 150), 1));

        assertThat(result).containsEntry("reportName", "Q3").containsEntry("rowCount", 150);
        assertThat((double) result.get("totalRevenue")).isPositive();
    }

    @Test
    void stopsQuicklyWhenInterrupted() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<Map<String, Object>> future = executor.submit(() -> handler.execute(
                new JobContext(UUID.randomUUID(), Map.of("reportName", "Huge", "rows", 100_000), 1)));
        Thread.sleep(300);

        long start = System.nanoTime();
        future.cancel(true);
        executor.shutdown();
        assertThat(executor.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(1000);
    }

    @Test
    void validatesPayload() {
        assertThatThrownBy(() -> handler.validate(Map.of("rows", 10)))
                .isInstanceOf(InvalidJobPayloadException.class).hasMessageContaining("reportName");
        assertThatThrownBy(() -> handler.validate(Map.of("reportName", "x", "rows", 0)))
                .isInstanceOf(InvalidJobPayloadException.class);
        assertThatThrownBy(() -> handler.validate(Map.of("reportName", "x", "rows", 1.5)))
                .isInstanceOf(InvalidJobPayloadException.class);
    }
}
