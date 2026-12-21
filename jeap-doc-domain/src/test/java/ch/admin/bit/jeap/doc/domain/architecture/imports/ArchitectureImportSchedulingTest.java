package ch.admin.bit.jeap.doc.domain.architecture.imports;

import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronExpression;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The two lease rules, which are only ever exercised while a service starts.
 * <p>
 * Both refuse at startup rather than at the first import, because an import runs a quarter of an hour later
 * and a configuration mistake found then is one found by an operator rather than by a deployment.
 */
class ArchitectureImportSchedulingTest {

    @Test
    void configureTasks_whenTheLeaseIsShorterThanTheKeepAliveMinimum_thenItRefusesToStart() {
        ArchitectureImportProperties properties = new ArchitectureImportProperties();
        properties.setLockLease(Duration.ofSeconds(10));

        assertThatIllegalStateException()
                .isThrownBy(() -> schedulingWith(properties).configureTasks(new ScheduledTaskRegistrar()))
                .withMessageContaining("lock-lease");
    }

    /**
     * A lease that runs out while a run is still fetching asks for a second instance to start one beside it.
     * The keep-alive makes that unlikely rather than impossible, and a check costs an if.
     */
    @Test
    void configureTasks_whenTheLeaseWouldExpireBeforeTheDeadline_thenItRefusesToStart() {
        ArchitectureImportProperties properties = new ArchitectureImportProperties();
        properties.setTimeout(Duration.ofMinutes(10));
        properties.setLockLease(Duration.ofMinutes(5));

        assertThatIllegalStateException()
                .isThrownBy(() -> schedulingWith(properties).configureTasks(new ScheduledTaskRegistrar()))
                .withMessageContaining("timeout");
    }

    @Test
    void configureTasks_whenTheDefaultsAreLeftAlone_thenItStarts() {
        assertThatCode(() -> schedulingWith(new ArchitectureImportProperties())
                .configureTasks(new ScheduledTaskRegistrar())).doesNotThrowAnyException();
    }

    /** An empty cron means never, even with an architecture repository configured. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void configureTasks_whenTheCronIsEmpty_thenNothingIsScheduled(String cron) {
        ArchitectureImportProperties properties = new ArchitectureImportProperties();
        properties.setCron(cron);
        ArchitectureImportJob job = mock(ArchitectureImportJob.class);
        when(job.environments()).thenReturn(List.of("staging"));
        ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();

        new ArchitectureImportScheduling(job, properties, mock(ArchitectureImportQueue.class), Clock.systemUTC())
                .configureTasks(registrar);

        assertThat(registrar.getCronTaskList()).isEmpty();
        assertThat(registrar.hasTasks()).isFalse();
    }

    /**
     * The default schedule, asserted by what it does rather than by its text: one import an hour, at a quarter
     * to. More often than that produces nothing a reader can see, because the sites are published hourly.
     */
    @Test
    void cron_whenItIsLeftAtItsDefault_thenAnImportRunsHourlyAtAQuarterTo() {
        CronExpression cron = CronExpression.parse(new ArchitectureImportProperties().getCron());

        LocalDateTime first = cron.next(LocalDateTime.of(2026, 9, 3, 5, 0));
        assertThat(first).isEqualTo(LocalDateTime.of(2026, 9, 3, 5, 45));
        assertThat(cron.next(first)).isEqualTo(LocalDateTime.of(2026, 9, 3, 6, 45));
    }

    /**
     * What the schedule is <b>for</b>: the import is what publishes the documentation, so it runs on the hour
     * it is meant to be read on. It asks for every part of every site documenting the environment it read, and
     * the parts whose content has not moved are skipped.
     */
    @Test
    void cron_whenItIsLeftAtItsDefault_thenItRunsThroughTheWorkingDay() {
        CronExpression cron = CronExpression.parse(new ArchitectureImportProperties().getCron());

        LocalDateTime middleOfTheMorning = LocalDateTime.of(2026, 9, 3, 9, 30);
        assertThat(cron.next(middleOfTheMorning)).isEqualTo(LocalDateTime.of(2026, 9, 3, 9, 45));
    }

    private static ArchitectureImportScheduling schedulingWith(ArchitectureImportProperties properties) {
        // The job is never asked anything: an instance with no environment configured schedules nothing, which
        // is what makes the checks the only thing under test here.
        ArchitectureImportJob job = mock(ArchitectureImportJob.class);
        return new ArchitectureImportScheduling(job, properties, mock(ArchitectureImportQueue.class), Clock.systemUTC());
    }
}
