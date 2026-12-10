package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportPickup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogWebhook;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeploymentLogWebhookControllerTest {

    @Test
    void logMessagesStayOnOneLineWithoutChangingTheDeduplicationKey() {
        DeploymentLogImportPickup pickup = mock();
        when(pickup.whenNotifiedByWebhook(Optional.empty())).thenReturn(false, true);
        var controller = new DeploymentLogWebhookController(new DeploymentLogWebhook(pickup, Clock.systemUTC()));
        var deployment = new DeploymentLogWebhookDto.DeploymentDto("dep\u0085id", null, null);
        var event = new DeploymentLogWebhookDto("e\r\n1", "unknown\u2028type", null, deployment, null,
                null, null, null, false);
        var other = new DeploymentLogWebhookDto("e__1", "unknown\u2028type", null, deployment, null,
                null, null, null, false);

        Logger logger = (Logger) LoggerFactory.getLogger(DeploymentLogWebhook.class);
        Level oldLevel = logger.getLevel();
        var messages = new ListAppender<ILoggingEvent>();
        messages.start();
        logger.addAppender(messages);
        logger.setLevel(Level.DEBUG);
        try {
            controller.notifyOfADeployment(event);
            controller.notifyOfADeployment(event);
            controller.notifyOfADeployment(event);
            controller.notifyOfADeployment(other);

            verify(pickup, times(3)).whenNotifiedByWebhook(Optional.empty());
            assertThat(messages.list).extracting(ILoggingEvent::getFormattedMessage)
                    .allSatisfy(line -> assertThat(line).doesNotContain("\r", "\n", "\u0085", "\u2028"))
                    .anySatisfy(line -> assertThat(line).contains("e__1 (unknown_type of dep_id)"))
                    .anySatisfy(line -> assertThat(line).contains("already accepted, ignored"));
        } finally {
            logger.setLevel(oldLevel);
            logger.detachAppender(messages);
            messages.stop();
        }
    }
}
