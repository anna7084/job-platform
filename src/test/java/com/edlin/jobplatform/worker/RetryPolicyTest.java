package com.edlin.jobplatform.worker;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    private final RetryPolicy policy = new RetryPolicy(Duration.ofSeconds(2), Duration.ofSeconds(60));

    @Test
    void delayDoublesAfterEachFailedAttempt() {
        assertThat(policy.delayBeforeNextAttempt(1)).isEqualTo(Duration.ofSeconds(2));
        assertThat(policy.delayBeforeNextAttempt(2)).isEqualTo(Duration.ofSeconds(4));
        assertThat(policy.delayBeforeNextAttempt(3)).isEqualTo(Duration.ofSeconds(8));
        assertThat(policy.delayBeforeNextAttempt(4)).isEqualTo(Duration.ofSeconds(16));
    }

    @Test
    void delayIsCappedAtMax() {
        assertThat(policy.delayBeforeNextAttempt(6)).isEqualTo(Duration.ofSeconds(60));
        assertThat(policy.delayBeforeNextAttempt(1000)).isEqualTo(Duration.ofSeconds(60));
    }
}
