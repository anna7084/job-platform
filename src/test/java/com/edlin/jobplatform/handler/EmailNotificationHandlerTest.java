package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.exception.InvalidJobPayloadException;
import com.edlin.jobplatform.exception.TransientJobException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailNotificationHandlerTest {

    private final EmailNotificationHandler handler = new EmailNotificationHandler();
    private final Map<String, Object> payload = Map.of("to", "a@b.com", "subject", "Hi", "failUntilAttempt", 3);

    @Test
    void failsWithTransientErrorBeforeTheConfiguredAttempt() {
        assertThatThrownBy(() -> handler.execute(new JobContext(UUID.randomUUID(), payload, 1)))
                .isInstanceOf(TransientJobException.class);
        assertThatThrownBy(() -> handler.execute(new JobContext(UUID.randomUUID(), payload, 2)))
                .isInstanceOf(TransientJobException.class);
    }

    @Test
    void succeedsFromTheConfiguredAttempt() throws InterruptedException {
        Map<String, Object> result = handler.execute(new JobContext(UUID.randomUUID(), payload, 3));
        assertThat(result).containsEntry("deliveredOnAttempt", 3).containsEntry("to", "a@b.com");
    }

    @Test
    void rejectsInvalidAddress() {
        assertThatThrownBy(() -> handler.validate(Map.of("to", "not-an-email", "subject", "Hi")))
                .isInstanceOf(InvalidJobPayloadException.class);
    }
}
