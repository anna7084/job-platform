package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.exception.InvalidJobPayloadException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Template Method pattern: {@link #execute} always validates first, then calls the
 * subclass's {@link #doExecute}. Also holds small payload-parsing helpers shared by handlers.
 */
public abstract class AbstractJobHandler implements JobHandler {

    @Override
    public final Map<String, Object> execute(JobContext context) throws InterruptedException {
        validate(context.payload());
        return doExecute(context);
    }

    protected abstract Map<String, Object> doExecute(JobContext context) throws InterruptedException;

    /** Simulates work in small slices so that cancellation (thread interrupt) is noticed quickly. */
    protected static void simulateWork(long totalMillis) throws InterruptedException {
        long remaining = totalMillis;
        while (remaining > 0) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Job cancelled");
            }
            long slice = Math.min(50, remaining);
            Thread.sleep(slice);
            remaining -= slice;
        }
    }

    // ---------- payload helpers ----------

    protected static String requireString(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (!(value instanceof String s) || s.isBlank()) {
            throw new InvalidJobPayloadException("'" + key + "' is required and must be a non-empty string");
        }
        return s;
    }

    protected static int optionalInt(Map<String, Object> payload, String key, int defaultValue, int min, int max) {
        Object value = payload.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) {
            throw new InvalidJobPayloadException("'" + key + "' must be a whole number");
        }
        int i = n.intValue();
        if (i < min || i > max) {
            throw new InvalidJobPayloadException("'" + key + "' must be between " + min + " and " + max);
        }
        return i;
    }

    protected static List<Double> requireNumberList(Map<String, Object> payload, String key, int maxSize) {
        Object value = payload.get(key);
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw new InvalidJobPayloadException("'" + key + "' is required and must be a non-empty array of numbers");
        }
        if (list.size() > maxSize) {
            throw new InvalidJobPayloadException("'" + key + "' may contain at most " + maxSize + " numbers");
        }
        List<Double> numbers = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof Number n)) {
                throw new InvalidJobPayloadException("'" + key + "' must contain only numbers, found: " + item);
            }
            numbers.add(n.doubleValue());
        }
        return numbers;
    }
}
