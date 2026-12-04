package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.domain.JobType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes statistics over a list of numbers.
 * <p>Payload: {@code {"numbers": [4, 8, 15, 16, 23, 42]}} (1–100000 numbers)
 */
@Component
public class DataProcessingHandler extends AbstractJobHandler {

    static final int MAX_NUMBERS = 100_000;

    @Override
    public JobType type() {
        return JobType.DATA_PROCESSING;
    }

    @Override
    public void validate(Map<String, Object> payload) {
        requireNumberList(payload, "numbers", MAX_NUMBERS);
    }

    @Override
    protected Map<String, Object> doExecute(JobContext context) throws InterruptedException {
        List<Double> numbers = new ArrayList<>(requireNumberList(context.payload(), "numbers", MAX_NUMBERS));
        simulateWork(300); // pretend the data had to be fetched

        Collections.sort(numbers); // O(n log n), needed for the median
        int n = numbers.size();
        double sum = 0;
        for (double x : numbers) {
            sum += x;
        }
        double mean = sum / n;
        double squaredDiffs = 0;
        for (double x : numbers) {
            squaredDiffs += (x - mean) * (x - mean);
        }
        double median = (n % 2 == 1)
                ? numbers.get(n / 2)
                : (numbers.get(n / 2 - 1) + numbers.get(n / 2)) / 2.0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", n);
        result.put("sum", sum);
        result.put("min", numbers.get(0));
        result.put("max", numbers.get(n - 1));
        result.put("mean", mean);
        result.put("median", median);
        result.put("standardDeviation", Math.sqrt(squaredDiffs / n));
        return result;
    }
}
