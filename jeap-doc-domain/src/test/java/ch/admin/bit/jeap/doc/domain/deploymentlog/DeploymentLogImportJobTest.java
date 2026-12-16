package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.port.ExclusiveWork;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * One instance imports at a time, under one lock for all three runs, and a build is asked for when the import
 * says so.
 */
class DeploymentLogImportJobTest {

    private DeploymentLogImport deploymentLogImport;
    private DocumentationBuildTrigger trigger;
    private RecordingLocks locks;

    @BeforeEach
    void setUp() {
        deploymentLogImport = mock(DeploymentLogImport.class);
        trigger = mock(DocumentationBuildTrigger.class);
        locks = new RecordingLocks(true);
    }

    @Test
    void everyRun_thenItRunsUnderTheSameLock() {
        DeploymentLogImportJob job = jobUnderTest();

        job.importScoped(DeploymentLogImportScope.empty());
        job.importHourly();
        job.importFull();

        assertThat(locks.taken).containsExactly("deploymentLogImport", "deploymentLogImport", "deploymentLogImport");
    }

    @Test
    void importHourly_whenAnotherInstanceHoldsTheLock_thenNothingRunsAndNoBuildIsAskedFor() {
        locks = new RecordingLocks(false);

        assertThat(jobUnderTest().importHourly()).isFalse();

        verifyNoInteractions(deploymentLogImport);
        verifyNoInteractions(trigger);
    }

    /** The hourly import asks for every part: the lists move with the time, whatever it imported. */
    @Test
    void importHourly_whenTheImportAsksForABuild_thenEveryPartOfTheDeploymentLogSitesIsAskedFor() {
        when(deploymentLogImport.hourly()).thenReturn(true);

        assertThat(jobUnderTest().importHourly()).isTrue();

        verify(trigger).requestBecauseTheDeploymentLogWasReconciled();
        verifyNoMoreInteractions(trigger);
    }

    @Test
    void importFull_whenTheImportAsksForABuild_thenEveryPartOfTheDeploymentLogSitesIsAskedFor() {
        when(deploymentLogImport.full()).thenReturn(true);

        assertThat(jobUnderTest().importFull()).isTrue();

        verify(trigger).requestBecauseTheDeploymentLogWasReconciled();
        verifyNoMoreInteractions(trigger);
    }

    /**
     * A scoped import asks for the parts of what its webhook calls named, with the scope they were merged into -
     * which also carries when the first call was received, where the webhook-to-publication metric starts.
     */
    @Test
    void importScoped_whenTheImportAsksForABuild_thenThePartsOfItsScopeAreAskedFor() {
        Instant first = Instant.parse("2026-10-20T12:00:00Z");
        DeploymentLogImportScope scope = scope("a", first).merge(scope("b", first.plusSeconds(5)));
        when(deploymentLogImport.scoped(scope)).thenReturn(true);

        assertThat(jobUnderTest().importScoped(scope)).isTrue();

        ArgumentCaptor<DeploymentLogImportScope> asked = ArgumentCaptor.captor();
        verify(trigger).requestBecauseTheDeploymentLogWasImported(asked.capture());
        assertThat(asked.getValue()).isEqualTo(scope);
        assertThat(asked.getValue().notifiedAt()).isEqualTo(first);
        verifyNoMoreInteractions(trigger);
    }

    private static DeploymentLogImportScope scope(String externalId, Instant receivedAt) {
        return DeploymentLogImportScope.of(new DeploymentLogImportScope.DeploymentNotice(externalId, null,
                        LocalDate.of(2026, 10, 20)), "orders", false, Set.of())
                .notifiedAt(receivedAt);
    }

    @Test
    void importScoped_whenNothingWasStored_thenNoBuildIsAskedFor() {
        DeploymentLogImportScope scope = DeploymentLogImportScope.empty();
        when(deploymentLogImport.scoped(scope)).thenReturn(false);

        jobUnderTest().importScoped(scope);

        verifyNoInteractions(trigger);
    }

    @Test
    void importFull_whenAskingFails_thenNoExceptionEscapes() {
        when(deploymentLogImport.full()).thenReturn(true);
        when(trigger.requestBecauseTheDeploymentLogWasReconciled()).thenThrow(new IllegalStateException("gone"));

        assertThat(jobUnderTest().importFull()).isTrue();
    }

    private DeploymentLogImportJob jobUnderTest() {
        return new DeploymentLogImportJob(deploymentLogImport, locks, trigger);
    }

    private static final class RecordingLocks implements ExclusiveWork {

        private final boolean granting;
        private final List<String> taken = new ArrayList<>();

        private RecordingLocks(boolean granting) {
            this.granting = granting;
        }

        @Override
        public <T> Optional<T> underLock(String name, Duration lease, Supplier<T> work) {
            taken.add(name);
            return granting ? Optional.ofNullable(work.get()) : Optional.empty();
        }
    }
}
