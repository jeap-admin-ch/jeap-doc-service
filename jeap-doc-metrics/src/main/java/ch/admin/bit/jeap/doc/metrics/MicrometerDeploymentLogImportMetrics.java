package ch.admin.bit.jeap.doc.metrics;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportMetrics;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * What the deployment-log import reports about itself.
 * <p>
 * The one to alarm on is the age of the last successful hourly run: the site goes on being published from what
 * was imported before, so an import that stopped working is not visible from the outside.
 */
@Component
@RequiredArgsConstructor
public class MicrometerDeploymentLogImportMetrics implements DeploymentLogImportMetrics, MeterBinder {

    private static final String IMPORT = "jeap.doc.deploymentlog.import";
    private static final String ITEMS = "jeap.doc.deploymentlog.import.items";
    private static final String DEPLOYMENTS = "jeap.doc.deploymentlog.deployments";
    private static final String LAST_SUCCESS_AGE = "jeap.doc.deploymentlog.import.last.success.age";
    private static final String RUN_TAG = "run";
    private static final String RESULT_TAG = "result";
    private static final String ITEM_TAG = "item";
    private static final String OUTCOME_TAG = "outcome";

    /** The runs on a schedule. A scoped run happens only when a webhook call arrives, so its age says nothing. */
    private static final List<DeploymentLogImportRun> SCHEDULED =
            List.of(DeploymentLogImportRun.HOURLY, DeploymentLogImportRun.FULL);

    private final DeploymentLogImportRepository imports;
    /** Through a provider: the module that supplies the port may be absent, and a binder must not stop a start. */
    private final ObjectProvider<DeploymentLogUpstream> upstream;
    private final Clock clock;

    private MeterRegistry registry;

    @Override
    public void bindTo(MeterRegistry registry) {
        this.registry = registry;
        // An instance without a Deployment Log Service gets no gauge, rather than one that reads NaN for ever.
        DeploymentLogUpstream configured = upstream.getIfUnique();
        if (configured == null || !configured.isConfigured()) {
            return;
        }
        for (DeploymentLogImportRun run : SCHEDULED) {
            Gauge.builder(LAST_SUCCESS_AGE, () -> ageOfLastSuccess(run))
                    .tags(Tags.of(RUN_TAG, tagOf(run)))
                    .description("Seconds since this import last completed without failures, including runs with skipped items")
                    .baseUnit("seconds")
                    .register(registry);
        }
        // NaN and not zero until a run has succeeded: zero is what an upstream that lost its data reports.
        Gauge.builder(DEPLOYMENTS, this::deploymentsStored)
                .description("Deployments stored at the latest scheduled import that completed without failures")
                .register(registry);
    }

    @Override
    public void imported(DeploymentLogImportRun run, DeploymentLogImportOutcome outcome, Duration duration) {
        if (registry == null) {
            return;
        }
        Timer.builder(IMPORT)
                .tag(RUN_TAG, tagOf(run))
                .tag(RESULT_TAG, tagOf(outcome))
                .register(registry)
                .record(duration);
    }

    @Override
    public void items(String item, String outcome, int count) {
        if (registry == null || count == 0) {
            return;
        }
        Counter.builder(ITEMS)
                .tag(ITEM_TAG, item)
                .tag(OUTCOME_TAG, outcome)
                .register(registry)
                .increment(count);
    }

    private double ageOfLastSuccess(DeploymentLogImportRun run) {
        DeploymentLogImportState state = imports.state(run);
        return state.lastSuccessAt() == null ? Double.NaN
                : Duration.between(state.lastSuccessAt(), clock.instant()).toMillis() / 1000d;
    }

    private double deploymentsStored() {
        return SCHEDULED.stream()
                .map(imports::state)
                .filter(DeploymentLogImportState::hasEverSucceeded)
                .max(Comparator.comparing(DeploymentLogImportState::lastSuccessAt))
                .map(DeploymentLogImportState::lastSuccessCount)
                .map(Long::doubleValue)
                .orElse(Double.NaN);
    }

    private static String tagOf(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
