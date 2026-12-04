package com.edlin.jobplatform.handler;

import com.edlin.jobplatform.domain.JobType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobHandlerFactoryTest {

    @Test
    void returnsTheHandlerForEachType() {
        JobHandlerFactory factory = new JobHandlerFactory(List.of(
                new ReportGenerationHandler(), new DataProcessingHandler(), new EmailNotificationHandler()));

        assertThat(factory.supportedTypes()).containsExactlyInAnyOrder(JobType.values());
        assertThat(factory.getHandler(JobType.DATA_PROCESSING)).isInstanceOf(DataProcessingHandler.class);
    }

    @Test
    void failsFastOnDuplicateHandlers() {
        assertThatThrownBy(() -> new JobHandlerFactory(List.of(new DataProcessingHandler(), new DataProcessingHandler())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DATA_PROCESSING");
    }
}
