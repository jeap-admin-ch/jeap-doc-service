package ch.admin.bit.jeap.doc.metrics;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the deployment-log import reports about itself. The meter names are literals on purpose: dashboards and
 * alerts are written against these strings.
 */
class MicrometerDeploymentLogImportMetricsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    private SimpleMeterRegistry registry;
    private InMemoryImports imports;
    private MicrometerDeploymentLogImportMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        imports = new InMemoryImports();
        metrics = new MicrometerDeploymentLogImportMetrics(imports, providerOf(upstream(true)),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void bindTo_thenTheScheduledRunsReportBeforeEitherHasRun() {
        metrics.bindTo(registry);

        assertThat(registry.find("jeap.doc.deploymentlog.import.last.success.age").gauges()).hasSize(2);
        assertThat(registry.find("jeap.doc.deploymentlog.import.last.success.age").tag("run", "hourly").gauge()
                .value()).describedAs("never imported reads NaN, not zero").isNaN();
        assertThat(registry.find("jeap.doc.deploymentlog.deployments").gauge().value()).isNaN();
    }

    @Test
    void lastSuccessAge_thenTheAgeOfTheLastSuccessInSeconds() {
        imports.save(imports.state(DeploymentLogImportRun.HOURLY)
                .finished(7, NOW.minusSeconds(900), DeploymentLogImportOutcome.CHANGED, true, null));

        metrics.bindTo(registry);

        assertThat(registry.find("jeap.doc.deploymentlog.import.last.success.age").tag("run", "hourly").gauge()
                .value()).isEqualTo(900d);
    }

    @Test
    void deployments_thenTheCountOfTheLatestSuccessfulScheduledRun() {
        imports.save(imports.state(DeploymentLogImportRun.FULL)
                .finished(400, NOW.minusSeconds(7200), DeploymentLogImportOutcome.CHANGED, true, null));
        DeploymentLogImportState hourly = imports.state(DeploymentLogImportRun.HOURLY)
                .finished(412, NOW.minusSeconds(60), DeploymentLogImportOutcome.PARTIAL, true, "oversize resource");
        imports.save(hourly.finished(419, NOW, DeploymentLogImportOutcome.PARTIAL, false, "one day failed"));

        metrics.bindTo(registry);

        assertThat(registry.find("jeap.doc.deploymentlog.deployments").gauge().value()).isEqualTo(412d);
        assertThat(registry.find("jeap.doc.deploymentlog.import.last.success.age").tag("run", "hourly").gauge()
                .value()).isEqualTo(60d);
        assertThat(imports.state(DeploymentLogImportRun.HOURLY).deploymentCount()).isEqualTo(419);
    }

    @Test
    void bindTo_whenNoDeploymentLogServiceIsConfigured_thenNothingIsBound() {
        new MicrometerDeploymentLogImportMetrics(imports, providerOf(upstream(false)), Clock.fixed(NOW, ZoneOffset.UTC))
                .bindTo(registry);
        new MicrometerDeploymentLogImportMetrics(imports, providerOf(null), Clock.fixed(NOW, ZoneOffset.UTC))
                .bindTo(registry);

        assertThat(registry.find("jeap.doc.deploymentlog.import.last.success.age").gauges()).isEmpty();
        assertThat(registry.find("jeap.doc.deploymentlog.deployments").gauges()).isEmpty();
    }

    @Test
    void imported_thenTheRunIsTimedAndTaggedWithWhatItDid() {
        metrics.bindTo(registry);

        metrics.imported(DeploymentLogImportRun.SCOPED, DeploymentLogImportOutcome.PARTIAL, Duration.ofSeconds(2));

        assertThat(registry.find("jeap.doc.deploymentlog.import").tag("run", "scoped").tag("result", "partial")
                .timer().count()).isEqualTo(1);
    }

    @Test
    void items_thenOneCounterPerItemAndOutcome() {
        metrics.bindTo(registry);

        metrics.items("day", "stored", 3);
        metrics.items("day", "stored", 2);
        metrics.items("deployment", "skipped", 0);

        assertThat(registry.find("jeap.doc.deploymentlog.import.items").tag("item", "day").tag("outcome", "stored")
                .counter().count()).isEqualTo(5d);
        assertThat(registry.find("jeap.doc.deploymentlog.import.items").tag("item", "deployment").counter())
                .isNull();
    }

    private static DeploymentLogUpstream upstream(boolean configured) {
        DeploymentLogUpstream upstream = mock(DeploymentLogUpstream.class);
        when(upstream.isConfigured()).thenReturn(configured);
        return upstream;
    }

    private static ObjectProvider<DeploymentLogUpstream> providerOf(DeploymentLogUpstream upstream) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        if (upstream != null) {
            beans.addBean("deploymentLogUpstream", upstream);
        }
        return beans.getBeanProvider(DeploymentLogUpstream.class);
    }

    private static final class InMemoryImports implements DeploymentLogImportRepository {

        private final Map<DeploymentLogImportRun, DeploymentLogImportState> states =
                new EnumMap<>(DeploymentLogImportRun.class);

        @Override
        public DeploymentLogImportState state(DeploymentLogImportRun run) {
            return states.getOrDefault(run, DeploymentLogImportState.none(run));
        }

        @Override
        public void save(DeploymentLogImportState state) {
            states.put(state.run(), state);
        }
    }
}
