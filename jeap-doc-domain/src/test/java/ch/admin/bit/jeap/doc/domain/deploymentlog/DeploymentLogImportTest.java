package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogImportProperties;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportMetrics;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUnavailableException;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The deployment-log import: only what moved is read, a changed day replaces its deployments, and a webhook call
 * reads what it names and nothing else.
 */
class DeploymentLogImportTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:15:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    private FakeUpstream upstream;
    private InMemoryResources resources;
    private InMemoryDeployments deployments;
    private InMemoryImports imports;
    private DeploymentLogImportProperties properties;
    private DeploymentLogImport deploymentLogImport;

    @BeforeEach
    void setUp() {
        upstream = new FakeUpstream();
        resources = new InMemoryResources();
        deployments = new InMemoryDeployments();
        imports = new InMemoryImports();
        properties = new DeploymentLogImportProperties();
        properties.setReplicaLagPause(Duration.ZERO);
        properties.setDaysBack(30);
        deploymentLogImport = new DeploymentLogImport(upstream, resources, deployments, imports,
                DeploymentLogImportMetrics.NONE, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void hourly_whenNoDeploymentLogServiceIsConfigured_thenNothingIsRead() {
        upstream.configured = false;

        assertThat(deploymentLogImport.hourly()).isFalse();
        assertThat(upstream.requests).isEmpty();
    }

    @Test
    void hourly_whenNothingIsStoredYet_thenEveryDayIsRead() {
        upstream.day(LocalDate.of(2020, 1, 1), deployment("old-1", LocalDate.of(2020, 1, 1)));
        upstream.day(YESTERDAY, deployment("new-1", YESTERDAY));

        assertThat(deploymentLogImport.hourly()).isTrue();

        assertThat(upstream.requests).contains("days from null");
        assertThat(deployments.byId).containsOnlyKeys("old-1", "new-1");
        assertThat(imports.state(DeploymentLogImportRun.FULL).lastOutcome()).isEqualTo(DeploymentLogImportOutcome.CHANGED);
    }

    @Test
    void hourly_afterSuccessfulFullImport_thenOnlyTheRecentDaysAreListed() {
        upstream.day(YESTERDAY, deployment("new-1", YESTERDAY));
        deploymentLogImport.full();
        upstream.requests.clear();

        deploymentLogImport.hourly();

        assertThat(upstream.requests).contains("days from " + TODAY.minusDays(30));
    }

    @Test
    void hourly_whenADayIsUnchanged_thenItIsNotRead() {
        upstream.day(YESTERDAY, deployment("new-1", YESTERDAY));
        deploymentLogImport.full();
        upstream.requests.clear();

        assertThat(deploymentLogImport.hourly()).isTrue();

        assertThat(upstream.requests).noneMatch(request -> request.startsWith("day "));
        assertThat(imports.state(DeploymentLogImportRun.HOURLY).lastOutcome())
                .isEqualTo(DeploymentLogImportOutcome.UNCHANGED);
    }

    /** A build is asked for even when nothing changed: the display windows move with the clock. */
    @Test
    void hourly_whenNothingChanged_thenABuildIsStillAskedFor() {
        upstream.day(YESTERDAY, deployment("new-1", YESTERDAY));
        deploymentLogImport.full();

        assertThat(deploymentLogImport.hourly()).isTrue();
    }

    @Test
    void hourly_whenADayChanged_thenItsDeploymentsAreReplacedWhole() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY), deployment("b", YESTERDAY));
        deploymentLogImport.full();

        upstream.day(YESTERDAY, deployment("a", YESTERDAY, "v2"));
        deploymentLogImport.hourly();

        assertThat(deployments.byId).containsOnlyKeys("a");
        assertThat(deployments.byId.get("a").etag()).isEqualTo("sha256:a-v2");
    }

    /** The index lags its days: a day that answers 304 against what is stored is confirmed, not replaced. */
    @Test
    void hourly_whenTheIndexListsAnOlderTagThanTheDay_thenTheStoredDayIsConfirmed() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY));
        deploymentLogImport.full();
        upstream.indexTagOverride.put(YESTERDAY, "sha256:lagging");

        deploymentLogImport.hourly();

        assertThat(deployments.confirmed).containsExactly(YESTERDAY);
        assertThat(imports.state(DeploymentLogImportRun.HOURLY).lastOutcome())
                .isEqualTo(DeploymentLogImportOutcome.UNCHANGED);
    }

    @Test
    void full_whenTheIndexNoLongerListsADay_thenTheDayIsRemoved() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY));
        upstream.day(TODAY, deployment("b", TODAY));
        deploymentLogImport.full();

        upstream.days.remove(YESTERDAY);
        deploymentLogImport.full();

        assertThat(deployments.byId).containsOnlyKeys("b");
        assertThat(deployments.days).containsOnlyKeys(TODAY);
    }

    @Test
    void hourly_whenDaysDisappear_thenOnlyWithdrawalsInTheWindowAreRemoved() {
        LocalDate boundary = TODAY.minusDays(30);
        LocalDate older = boundary.minusDays(1);
        upstream.day(boundary, deployment("recent", boundary));
        upstream.day(older, deployment("old", older));
        deploymentLogImport.full();

        upstream.days.clear();
        deploymentLogImport.hourly();

        assertThat(deployments.byId).containsOnlyKeys("old");
    }

    @Test
    void full_whenTheLastDayIsWithdrawn_thenItsDeploymentsAreRemoved() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY));
        deploymentLogImport.full();

        upstream.days.clear();
        deploymentLogImport.full();

        assertThat(deployments.byId).isEmpty();
        assertThat(deployments.days).isEmpty();
        assertThat(imports.state(DeploymentLogImportRun.FULL).lastOutcome()).isEqualTo(DeploymentLogImportOutcome.CHANGED);
    }

    @Test
    void hourly_afterAnEarlyWebhook_thenHistoricalDaysAreStillImported() {
        LocalDate old = TODAY.minusYears(1);
        upstream.day(old, deployment("old", old));
        upstream.day(TODAY, deployment("new", TODAY));
        upstream.deployment(deployment("new", TODAY));
        deploymentLogImport.scoped(scopeOf(notice("new", null, TODAY)));
        assertThat(deployments.days).containsOnlyKeys(TODAY);

        deploymentLogImport.hourly();

        assertThat(deployments.byId).containsOnlyKeys("old", "new");
    }

    @Test
    void hourly_afterAPartialBootstrap_thenRetriesHistoricalDays() {
        LocalDate old = TODAY.minusYears(1);
        upstream.day(old, deployment("old", old));
        upstream.day(TODAY, deployment("new", TODAY));
        upstream.failingDays.add(old);
        deploymentLogImport.hourly();
        assertThat(deployments.byId).containsOnlyKeys("new");
        upstream.failingDays.clear();

        deploymentLogImport.hourly();

        assertThat(deployments.byId).containsOnlyKeys("old", "new");
    }

    @Test
    void hourly_afterAFullRunThatOnlySkipped_thenReadsItsWindowOnly() {
        LocalDate old = TODAY.minusYears(1);
        upstream.day(old, deployment("old", old));
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");
        upstream.skipped.add("CURRENT_STATE orders");
        deploymentLogImport.hourly();
        assertThat(imports.state(DeploymentLogImportRun.FULL).lastOutcome())
                .isEqualTo(DeploymentLogImportOutcome.PARTIAL);

        upstream.day(old, deployment("old", old), deployment("old-2", old));
        deploymentLogImport.hourly();

        assertThat(deployments.byId).containsOnlyKeys("old");
        DeploymentLogImportState hourly = imports.state(DeploymentLogImportRun.HOURLY);
        assertThat(hourly.lastOutcome()).isEqualTo(DeploymentLogImportOutcome.PARTIAL);
        assertThat(hourly.lastSuccessAt()).isEqualTo(NOW);
        assertThat(hourly.lastSuccessCount()).isEqualTo(1L);
        assertThat(hourly.failureReason()).contains("could not be read");
    }

    @Test
    void full_whenTheDeploymentLogServiceIsUnreachable_thenTheRunFailsAndWhatIsStoredIsKept() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY));
        deploymentLogImport.full();

        upstream.unreachable = true;
        assertThat(deploymentLogImport.full()).isFalse();

        assertThat(deployments.byId).containsOnlyKeys("a");
        DeploymentLogImportState state = imports.state(DeploymentLogImportRun.FULL);
        assertThat(state.lastOutcome()).isEqualTo(DeploymentLogImportOutcome.FAILED);
        assertThat(state.lastSuccessAt()).isEqualTo(NOW);
        assertThat(state.failureReason()).contains("unreachable");
    }

    @Test
    void full_whenOneDayCannotBeRead_thenTheOthersAreStoredAndTheRunIsPartial() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY));
        upstream.day(TODAY, deployment("b", TODAY));
        upstream.failingDays.add(YESTERDAY);

        assertThat(deploymentLogImport.full()).isTrue();

        assertThat(deployments.byId).containsOnlyKeys("b");
        assertThat(imports.state(DeploymentLogImportRun.FULL).lastOutcome())
                .isEqualTo(DeploymentLogImportOutcome.PARTIAL);
    }

    @Test
    void full_whenDayReadsKeepFailing_thenStopsSubmittingAndSummarizesTheOutage() {
        for (int i = 0; i < 40; i++) {
            LocalDate day = TODAY.minusDays(i);
            upstream.day(day, deployment("order-" + i, day));
            upstream.failingDays.add(day);
        }

        deploymentLogImport.full();

        long attempted = upstream.requests.stream().filter(request -> request.startsWith("day ")).count();
        assertThat(attempted).isBetween(5L, 8L); // Five failures plus at most three in flight.
        DeploymentLogImportState state = imports.state(DeploymentLogImportRun.FULL);
        assertThat(state.failureReason()).contains(attempted + " upstream failure(s)",
                (40 - attempted) + " item(s) not attempted", "answered 500");
        assertThat(state.lastSuccessAt()).isNull();
        assertThat(state.lastCompleteAt()).isNull();
    }

    @Test
    void full_whenFailuresAreSeparatedBySuccessfulReads_thenFinishesTheWindow() {
        properties.setDayConcurrency(1);
        for (int i = 0; i < 12; i++) {
            LocalDate day = TODAY.minusDays(i);
            upstream.day(day, deployment("order-" + i, day));
            if (i % 2 == 0) {
                upstream.failingDays.add(day);
            }
        }

        deploymentLogImport.full();

        assertThat(upstream.requests).filteredOn(request -> request.startsWith("day ")).hasSize(12);
        assertThat(imports.state(DeploymentLogImportRun.FULL).failureReason())
                .contains("6 upstream failure(s)", "0 item(s) not attempted");
    }

    @Test
    void full_whenTheSystemsIndexChanged_thenOnlyTheMovedResourcesAreRead() {
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "shipping", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "shipping", "f1");
        deploymentLogImport.full();

        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s2");
        upstream.requests.clear();
        deploymentLogImport.full();

        assertThat(upstream.requests).filteredOn(request -> request.startsWith("resource CURRENT_STATE")
                                                            || request.startsWith("resource VERSION_FLOWS"))
                .containsExactly("resource CURRENT_STATE orders");
        assertThat(resources.etagOf(DeploymentLogResourceKind.CURRENT_STATE, "orders")).isEqualTo("\"sha256:s2\"");
    }

    @Test
    void full_whenTheSystemsIndexNoLongerListsASystem_thenItsResourcesAreRemoved() {
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "shipping", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "shipping", "f1");
        deploymentLogImport.full();

        upstream.removeSystem("shipping");
        deploymentLogImport.full();

        assertThat(resources.keysOf(DeploymentLogResourceKind.CURRENT_STATE)).containsExactly("orders");
        assertThat(resources.keysOf(DeploymentLogResourceKind.VERSION_FLOWS)).containsExactly("orders");
        upstream.removeSystem("orders");
        deploymentLogImport.full();

        assertThat(resources.keysOf(DeploymentLogResourceKind.CURRENT_STATE)).isEmpty();
        assertThat(resources.keysOf(DeploymentLogResourceKind.VERSION_FLOWS)).isEmpty();
    }

    @Test
    void full_whenANonemptyIndexOmitsAResourceThatStillExists_thenKeepsTheResourceAndIndexTag() {
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "shipping", "s1");
        deploymentLogImport.full();
        String oldTag = resources.etagOf(DeploymentLogResourceKind.SYSTEMS_INDEX, null);
        upstream.omitted.add("CURRENT_STATE shipping");

        deploymentLogImport.full();

        assertThat(resources.keysOf(DeploymentLogResourceKind.CURRENT_STATE)).containsExactly("orders", "shipping");
        assertThat(resources.etagOf(DeploymentLogResourceKind.SYSTEMS_INDEX, null)).isEqualTo(oldTag);
        assertThat(imports.state(DeploymentLogImportRun.FULL).failureReason()).contains("shipping");

        upstream.removeSystem("shipping");
        deploymentLogImport.full();
        assertThat(resources.keysOf(DeploymentLogResourceKind.CURRENT_STATE)).containsExactly("orders");
        assertThat(resources.etagOf(DeploymentLogResourceKind.SYSTEMS_INDEX, null)).isNotEqualTo(oldTag);
    }

    @Test
    void full_whenALaterResourceReadFails_thenEarlierPayloadIsAlreadyStoredButTheIndexIsNotAdvanced() {
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");
        upstream.failingResource = "VERSION_FLOWS orders";

        deploymentLogImport.full();

        assertThat(resources.etagOf(DeploymentLogResourceKind.CURRENT_STATE, "orders")).isEqualTo("\"sha256:s1\"");
        assertThat(resources.findRef(DeploymentLogResourceKind.SYSTEMS_INDEX, null)).isEmpty();
        assertThat(imports.state(DeploymentLogImportRun.FULL).lastOutcome()).isEqualTo(DeploymentLogImportOutcome.PARTIAL);
    }

    @Test
    void full_whenAListedResourceCannotBeRead_thenTheIndexIsNotStoredAndNothingIsRemoved() {
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "shipping", "s1");
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "shipping", "f1");
        deploymentLogImport.full();
        String storedIndexTag = resources.etagOf(DeploymentLogResourceKind.SYSTEMS_INDEX, null);

        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s2");
        upstream.removeSystem("shipping");
        upstream.skipped.add("CURRENT_STATE orders");
        deploymentLogImport.full();

        assertThat(resources.etagOf(DeploymentLogResourceKind.SYSTEMS_INDEX, null)).isEqualTo(storedIndexTag);
        assertThat(resources.keysOf(DeploymentLogResourceKind.CURRENT_STATE)).contains("shipping");
        assertThat(imports.state(DeploymentLogImportRun.FULL).lastOutcome())
                .isEqualTo(DeploymentLogImportOutcome.PARTIAL);
    }

    @Test
    void scoped_thenOnlyWhatTheCallNamedIsRead() {
        upstream.deployment(deployment("orders-prod-1", TODAY));
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");
        upstream.offer(DeploymentLogResourceKind.CURRENT_STATE, "orders", "s1");
        upstream.offer(DeploymentLogResourceKind.JIRA_ISSUES, "PROJ", "j1");

        boolean changed = deploymentLogImport.scoped(DeploymentLogImportScope.of(
                notice("orders-prod-1", "\"sha256:orders-prod-1-v1\"", TODAY), "orders", true, Set.of("PROJ")));

        assertThat(changed).isTrue();
        assertThat(upstream.requests).containsExactly("deployment orders-prod-1", "resource VERSION_FLOWS orders",
                "resource CURRENT_STATE orders", "resource JIRA_ISSUES PROJ");
        assertThat(deployments.byId).containsOnlyKeys("orders-prod-1");
        assertThat(deployments.countQueries).isZero();
    }

    @Test
    void scoped_thenReportsTheScheduledSampleWithoutRecounting() {
        upstream.day(YESTERDAY, deployment("a", YESTERDAY));
        deploymentLogImport.full();
        upstream.deployment(deployment("b", TODAY));

        deploymentLogImport.scoped(scopeOf(notice("b", null, TODAY)));

        assertThat(deployments.countQueries).isOne();
        assertThat(imports.state(DeploymentLogImportRun.SCOPED).deploymentCount()).isOne();
        assertThat(deployments.byId).containsOnlyKeys("a", "b");
    }

    @Test
    void scoped_whenTheCurrentStateDidNotChange_thenItIsNotRead() {
        upstream.deployment(deployment("orders-prod-1", TODAY));
        upstream.offer(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "f1");

        deploymentLogImport.scoped(DeploymentLogImportScope.of(notice("orders-prod-1", null, TODAY), "orders", false,
                Set.of()));

        assertThat(upstream.requests).doesNotContain("resource CURRENT_STATE orders");
    }

    @Test
    void scoped_whenTheNamedTagIsHeldAlready_thenTheDeploymentIsNotRead() {
        upstream.deployment(deployment("orders-prod-1", TODAY));
        deploymentLogImport.scoped(scopeOf(notice("orders-prod-1", "sha256:orders-prod-1-v1", TODAY)));
        upstream.requests.clear();

        boolean changed = deploymentLogImport.scoped(
                scopeOf(notice("orders-prod-1", "\"sha256:orders-prod-1-v1\"", TODAY)));

        assertThat(upstream.requests).doesNotContain("deployment orders-prod-1");
        assertThat(changed).isFalse();
    }

    /** The upstream's read replica lags: an answer without the named tag is read once more after a pause. */
    @Test
    void scoped_whenTheFirstAnswerDoesNotCarryTheNamedTag_thenTheDeploymentIsReadOnceMore() {
        upstream.deployment(deployment("orders-prod-1", TODAY));
        upstream.deploymentAfterFirstRead = deployment("orders-prod-1", TODAY, "v2");

        deploymentLogImport.scoped(scopeOf(notice("orders-prod-1", "sha256:orders-prod-1-v2", TODAY)));

        assertThat(upstream.requests).filteredOn(request -> request.startsWith("deployment "))
                .containsExactly("deployment orders-prod-1", "deployment orders-prod-1");
        assertThat(deployments.byId.get("orders-prod-1").etag()).isEqualTo("sha256:orders-prod-1-v2");
    }

    @Test
    void scoped_whenADeploymentIsStored_thenItsDayIsMarkedStale() {
        upstream.day(TODAY, deployment("orders-prod-1", TODAY));
        deploymentLogImport.full();

        upstream.deployment(deployment("orders-prod-1", TODAY, "v2"));
        deploymentLogImport.scoped(scopeOf(notice("orders-prod-1", "sha256:orders-prod-1-v2", TODAY)));

        assertThat(deployments.days.get(TODAY).etag()).isNull();
    }

    @Test
    void hourly_whenADayIsStale_thenItIsReadWhateverTheIndexSays() {
        upstream.day(TODAY, deployment("orders-prod-1", TODAY));
        deploymentLogImport.full();
        deployments.markDayStale(TODAY);
        upstream.requests.clear();

        deploymentLogImport.hourly();

        assertThat(upstream.requests).contains("day " + TODAY + " unconditional");
        assertThat(deployments.days.get(TODAY).etag()).isNotNull();
    }

    @Test
    void scoped_whenTheDeploymentLogServiceIsUnreachable_thenNothingIsStoredAndTheRunFails() {
        upstream.unreachable = true;

        boolean changed = deploymentLogImport.scoped(scopeOf(notice("orders-prod-1", null, TODAY)));

        assertThat(changed).isFalse();
        assertThat(imports.state(DeploymentLogImportRun.SCOPED).lastOutcome())
                .isEqualTo(DeploymentLogImportOutcome.FAILED);
    }

    @Test
    void scoped_whenManyNoticesMeetAnOutage_thenBoundsReadsAndRecordsTheUnattemptedWork() {
        DeploymentLogImportScope scope = DeploymentLogImportScope.empty();
        for (int i = 0; i < 12; i++) {
            scope = scope.merge(scopeOf(notice("order-" + i, null, TODAY)));
        }
        upstream.unreachable = true;

        assertThat(deploymentLogImport.scoped(scope)).isFalse();

        assertThat(upstream.requests).hasSize(5);
        DeploymentLogImportState state = imports.state(DeploymentLogImportRun.SCOPED);
        assertThat(state.lastOutcome()).isEqualTo(DeploymentLogImportOutcome.FAILED);
        assertThat(state.failureReason()).contains("5 upstream failure(s)", "8 item(s) not attempted", "unreachable");
    }

    @Test
    void scoped_whenTheDeploymentIsNotThereEvenAfterThePause_thenNothingIsStored() {
        boolean changed = deploymentLogImport.scoped(scopeOf(notice("orders-prod-9", "sha256:x", TODAY)));

        assertThat(changed).isFalse();
        assertThat(upstream.requests).filteredOn(request -> request.startsWith("deployment "))
                .containsExactly("deployment orders-prod-9", "deployment orders-prod-9");
    }

    private static DeploymentLogImportScope scopeOf(DeploymentLogImportScope.DeploymentNotice notice) {
        return DeploymentLogImportScope.of(notice, "orders", false, Set.of());
    }

    private static DeploymentLogImportScope.DeploymentNotice notice(String externalId, String etag, LocalDate day) {
        return new DeploymentLogImportScope.DeploymentNotice(externalId, etag, day);
    }

    private static DeploymentLogDeployment deployment(String externalId, LocalDate day) {
        return deployment(externalId, day, "v1");
    }

    private static DeploymentLogDeployment deployment(String externalId, LocalDate day, String version) {
        return new DeploymentLogDeployment(externalId, day, "sha256:" + externalId + "-" + version, "orders",
                "orders-service", "PROD", day.atStartOfDay().toInstant(ZoneOffset.UTC),
                ("{\"externalId\":\"" + externalId + "\"}").getBytes(StandardCharsets.UTF_8));
    }

    /** The Deployment Log Service: answers 304 to a tag it holds, and records every request it gets. */
    private static final class FakeUpstream implements DeploymentLogUpstream {

        boolean configured = true;
        boolean unreachable;
        String failingResource;
        final List<String> requests = new CopyOnWriteArrayList<>();
        final Map<LocalDate, List<DeploymentLogDeployment>> days = new ConcurrentHashMap<>();
        final Map<LocalDate, String> indexTagOverride = new ConcurrentHashMap<>();
        final Set<LocalDate> failingDays = ConcurrentHashMap.newKeySet();
        final Map<String, DeploymentLogDeployment> deployments = new ConcurrentHashMap<>();
        DeploymentLogDeployment deploymentAfterFirstRead;
        /** "KIND key" to the version of its content. */
        final Map<String, String> resources = new TreeMap<>();
        final Set<String> omitted = ConcurrentHashMap.newKeySet();
        final Set<String> skipped = ConcurrentHashMap.newKeySet();

        void day(LocalDate day, DeploymentLogDeployment... content) {
            days.put(day, List.of(content));
        }

        void deployment(DeploymentLogDeployment deployment) {
            deployments.put(deployment.externalId(), deployment);
        }

        void offer(DeploymentLogResourceKind kind, String key, String version) {
            resources.put(kind + " " + key, version);
        }

        void removeSystem(String system) {
            resources.remove(DeploymentLogResourceKind.CURRENT_STATE + " " + system);
            resources.remove(DeploymentLogResourceKind.VERSION_FLOWS + " " + system);
        }

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public Fetch<DeploymentLogResource> resource(DeploymentLogResourceKind kind, String key, String knownEtag) {
            requests.add("resource " + kind + (key == null ? "" : " " + key));
            reachable();
            if ((kind + " " + key).equals(failingResource)) {
                throw new DeploymentLogUnavailableException("The resource is unavailable.");
            }
            String version = switch (kind) {
                case ENVIRONMENTS -> "e1";
                case SYSTEMS_INDEX, JIRA_PROJECTS_INDEX -> String.valueOf(entries(kind).hashCode());
                default -> resources.get(kind + " " + key);
            };
            if (version == null) {
                return Fetch.gone();
            }
            if (skipped.contains(kind + " " + key)) {
                return Fetch.skipped("it is too large");
            }
            String etag = "\"sha256:" + version + "\"";
            if (EntityTags.same(etag, knownEtag)) {
                return Fetch.unchanged();
            }
            byte[] body = version.getBytes(StandardCharsets.UTF_8);
            return Fetch.stored(new DeploymentLogResource(kind, key, etag, body, body.length, NOW));
        }

        @Override
        public List<DeploymentLogResourceRef> entriesOf(DeploymentLogResource index) {
            return entries(index.kind());
        }

        private List<DeploymentLogResourceRef> entries(DeploymentLogResourceKind indexKind) {
            List<DeploymentLogResourceRef> entries = new ArrayList<>();
            resources.forEach((kindAndKey, version) -> {
                String[] parts = kindAndKey.split(" ", 2);
                DeploymentLogResourceKind kind = DeploymentLogResourceKind.valueOf(parts[0]);
                if (indexKind.listedKinds().contains(kind) && !omitted.contains(kindAndKey)) {
                    // Without the quotes, as the indexes list them.
                    entries.add(new DeploymentLogResourceRef(kind, parts[1], "sha256:" + version));
                }
            });
            return entries;
        }

        @Override
        public List<DeploymentLogDayEntry> days(LocalDate from) {
            requests.add("days from " + from);
            reachable();
            return new TreeMap<>(days).entrySet().stream()
                    .filter(entry -> from == null || !entry.getKey().isBefore(from))
                    .map(entry -> new DeploymentLogDayEntry(entry.getKey(), entry.getValue().size(),
                            indexTagOverride.getOrDefault(entry.getKey(), tagOf(entry.getValue()))))
                    .toList();
        }

        @Override
        public Fetch<DeploymentLogDayContent> day(LocalDate day, String knownEtag) {
            requests.add("day " + day + (knownEtag == null ? " unconditional" : ""));
            reachable();
            if (failingDays.contains(day)) {
                throw new DeploymentLogUnavailableException("The day " + day + " answered 500.");
            }
            List<DeploymentLogDeployment> content = days.get(day);
            if (content == null) {
                return Fetch.gone();
            }
            String etag = "\"" + tagOf(content) + "\"";
            if (EntityTags.same(etag, knownEtag)) {
                return Fetch.unchanged();
            }
            return Fetch.stored(new DeploymentLogDayContent(day, etag, content));
        }

        @Override
        public Fetch<DeploymentLogDeployment> deployment(String externalId, String knownEtag) {
            boolean first = requests.stream().noneMatch(("deployment " + externalId)::equals);
            requests.add("deployment " + externalId);
            reachable();
            DeploymentLogDeployment deployment = !first && deploymentAfterFirstRead != null
                    ? deploymentAfterFirstRead : deployments.get(externalId);
            if (deployment == null) {
                return Fetch.gone();
            }
            if (EntityTags.same(deployment.etag(), knownEtag)) {
                return Fetch.unchanged();
            }
            return Fetch.stored(deployment);
        }

        private void reachable() {
            if (unreachable) {
                throw new DeploymentLogUnavailableException("The Deployment Log Service is unreachable.");
            }
        }

        private static String tagOf(List<DeploymentLogDeployment> content) {
            return "sha256:day-" + content.stream().map(DeploymentLogDeployment::etag).toList().hashCode();
        }
    }

    private static final class InMemoryResources implements DeploymentLogResourceRepository {

        private final Map<DeploymentLogResourceRef.Identity, DeploymentLogResource> stored = new LinkedHashMap<>();

        String etagOf(DeploymentLogResourceKind kind, String key) {
            return find(kind, key).map(DeploymentLogResource::etag).orElse(null);
        }

        List<String> keysOf(DeploymentLogResourceKind kind) {
            return stored.values().stream().filter(resource -> resource.kind() == kind)
                    .map(DeploymentLogResource::key).sorted().toList();
        }

        @Override
        public List<DeploymentLogResourceRef> findRefs(DeploymentLogResourceKind kind) {
            return stored.values().stream().filter(resource -> resource.kind() == kind)
                    .map(DeploymentLogResource::ref).toList();
        }

        @Override
        public Optional<DeploymentLogResourceRef> findRef(DeploymentLogResourceKind kind, String key) {
            return find(kind, key).map(DeploymentLogResource::ref);
        }

        @Override
        public Optional<DeploymentLogResource> find(DeploymentLogResourceKind kind, String key) {
            return Optional.ofNullable(stored.get(new DeploymentLogResourceRef(kind, key, null).identity()));
        }

        @Override
        public void store(Collection<DeploymentLogResource> resources) {
            resources.forEach(resource -> stored.put(resource.ref().identity(), resource));
        }

        @Override
        public void replace(DeploymentLogResource index, Collection<DeploymentLogResourceRef> removed) {
            removed.forEach(ref -> stored.remove(ref.identity()));
            store(List.of(index));
        }

        @Override
        public void confirm(Collection<DeploymentLogResourceRef> resources, Instant checkedAt) {
            // nothing to record in memory
        }
    }

    private static final class InMemoryDeployments implements DeploymentLogDeploymentRepository {

        int countQueries;
        final Map<String, DeploymentLogDeployment> byId = new ConcurrentHashMap<>();
        final Map<LocalDate, DeploymentLogDay> days = new ConcurrentHashMap<>();
        final List<LocalDate> confirmed = Collections.synchronizedList(new ArrayList<>());

        @Override
        public List<DeploymentLogDay> days(LocalDate from) {
            return days.values().stream().filter(day -> from == null || !day.day().isBefore(from)).toList();
        }

        @Override
        public void replaceDay(DeploymentLogDayContent day, Instant importedAt) {
            byId.values().removeIf(deployment -> deployment.day().equals(day.day()));
            day.deployments().forEach(deployment -> byId.put(deployment.externalId(), deployment));
            days.put(day.day(), new DeploymentLogDay(day.day(), day.etag(), day.deployments().size()));
        }

        @Override
        public void confirmDay(LocalDate day, Instant checkedAt) {
            confirmed.add(day);
        }

        @Override
        public void removeDays(Collection<LocalDate> removed) {
            removed.forEach(day -> {
                days.remove(day);
                byId.values().removeIf(deployment -> deployment.day().equals(day));
            });
        }

        @Override
        public void markDayStale(LocalDate day) {
            days.computeIfPresent(day, (ignored, stored) ->
                    new DeploymentLogDay(day, null, stored.deploymentCount()));
        }

        @Override
        public Optional<String> etagOf(String externalId) {
            return Optional.ofNullable(byId.get(externalId)).map(DeploymentLogDeployment::etag);
        }

        @Override
        public void store(DeploymentLogDeployment deployment, Instant importedAt) {
            days.putIfAbsent(deployment.day(), new DeploymentLogDay(deployment.day(), null, 0));
            byId.put(deployment.externalId(), deployment);
        }

        @Override
        public Optional<DeploymentLogDeployment> find(String externalId) {
            return Optional.ofNullable(byId.get(externalId));
        }

        @Override
        public long count() {
            countQueries++;
            return byId.size();
        }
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
