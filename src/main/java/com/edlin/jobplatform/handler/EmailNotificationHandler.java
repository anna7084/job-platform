package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.domain.JobType;
import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import com.edlin.jobplatform.exception.TransientJobException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Simulates sending an e-mail through a flaky mail server, which makes retries easy to demo.
 * <p>Payload: {@code {"to": "a@b.com", "subject": "Hi", "failUntilAttempt": 3}}
 * <br>{@code failUntilAttempt} (optional, 1–20): every attempt before this one fails with a
 * transient error. 3 means attempts 1 and 2 fail and attempt 3 succeeds.
 */
@Component
public class EmailNotificationHandler extends AbstractJobHandler {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationHandler.class);

    @Override
    public JobType type() {
        return JobType.EMAIL_NOTIFICATION;
    }

    @Override
    public void validate(Map<String, Object> payload) {
        String to = requireString(payload, "to");
        if (!to.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new InvalidJobPayloadException("'to' must be a valid e-mail address");
        }
        requireString(payload, "subject");
        optionalInt(payload, "failUntilAttempt", 0, 0, 20);
    }

    @Override
    protected Map<String, Object> doExecute(JobContext context) throws InterruptedException {
        Map<String, Object> payload = context.payload();
        int failUntilAttempt = optionalInt(payload, "failUntilAttempt", 0, 0, 20);

        simulateWork(200); // talking to the mail server

        if (context.attempt() < failUntilAttempt) {
            throw new TransientJobException("Mail server unavailable (simulated) on attempt " + context.attempt());
        }

        log.info("Sent e-mail to {} with subject '{}'", payload.get("to"), payload.get("subject"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("to", payload.get("to"));
        result.put("subject", payload.get("subject"));
        result.put("deliveredOnAttempt", context.attempt());
        result.put("sentAt", Instant.now().toString());
        return result;
    }
}
