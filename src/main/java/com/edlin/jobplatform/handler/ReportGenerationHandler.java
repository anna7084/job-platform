package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.domain.JobType;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Simulates generating a sales report: "reads" rows in batches (with a small delay per
 * batch, like a slow database) and aggregates them.
 * <p>Payload: {@code {"reportName": "Q3 sales", "rows": 500}} (rows: 1–100000, default 100)
 */
@Component
public class ReportGenerationHandler extends AbstractJobHandler {

    private static final int BATCH_SIZE = 100;
    private static final long DELAY_PER_BATCH_MS = 200;

    @Override
    public JobType type() {
        return JobType.REPORT_GENERATION;
    }

    @Override
    public void validate(Map<String, Object> payload) {
        requireString(payload, "reportName");
        optionalInt(payload, "rows", 100, 1, 100_000);
    }

    @Override
    protected Map<String, Object> doExecute(JobContext context) throws InterruptedException {
        String reportName = requireString(context.payload(), "reportName");
        int rows = optionalInt(context.payload(), "rows", 100, 1, 100_000);

        // seeded by the job id so the same job always produces the same report
        Random random = new Random(context.jobId().getMostSignificantBits());
        double totalRevenue = 0;
        double maxSale = 0;
        for (int processed = 0; processed < rows; processed += BATCH_SIZE) {
            int batch = Math.min(BATCH_SIZE, rows - processed);
            for (int i = 0; i < batch; i++) {
                double sale = 10 + random.nextDouble() * 990;
                totalRevenue += sale;
                maxSale = Math.max(maxSale, sale);
            }
            simulateWork(DELAY_PER_BATCH_MS);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reportName", reportName);
        result.put("rowCount", rows);
        result.put("totalRevenue", round2(totalRevenue));
        result.put("averageSale", round2(totalRevenue / rows));
        result.put("largestSale", round2(maxSale));
        result.put("generatedAt", Instant.now().toString());
        return result;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
