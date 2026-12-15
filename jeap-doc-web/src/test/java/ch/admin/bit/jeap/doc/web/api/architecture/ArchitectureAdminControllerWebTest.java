package ch.admin.bit.jeap.doc.web.api.architecture;

import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportQueue.Outcome;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportState;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportOutcome;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * What asking for an architecture import answers, and the state index of the imports.
 * <p>
 * A slice, not a unit test: the path variable, the status codes and the JSON of the records only act on a
 * request that goes through Spring MVC. Who may ask is {@code ApiAuthorizationMatrixWebTest}'s; what the queue
 * makes of a second ask is {@code ArchitectureImportQueueTest}'s, and what an import does is
 * {@code ArchitectureImportJobTest}'s and {@code LandscapeChainIT}'s.
 */
class ArchitectureAdminControllerWebTest extends WebSliceTestBase {

    @BeforeEach
    void twoEnvironmentsAreConfigured() {
        when(architectureImportJob.environments()).thenReturn(List.of("abn", "dev"));
        when(displayReads.importState(anyString(), any())).thenAnswer(invocation ->
                ArchitectureImportState.none(invocation.getArgument(0), invocation.getArgument(1)));
    }

    /**
     * One entry per configured environment, with an entry per import kind and the model first, because it is
     * what decides which systems exist and therefore which artifacts are orphans. Every kind is counted against
     * the enum: a kind added or dropped changes what a caller reads.
     */
    @Test
    void environments_thenEachConfiguredOneWithEveryKindModelFirst() {
        when(architectureModel.sourceUrlOf("abn")).thenReturn(Optional.of("https://archrepo.example.org"));
        when(displayReads.importState("abn", ArchitectureImportKind.MODEL)).thenReturn(
                new ArchitectureImportState("abn", ArchitectureImportKind.MODEL, "hash", null, true, 42,
                        NOW.minusSeconds(60), NOW.minusSeconds(50), ImportOutcome.REPLACED, null));

        MvcTestResult result = mvc.perform(get(ArchitectureApiPaths.ENVIRONMENTS)
                .with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].environment").asArray().containsExactly("abn", "dev");
        assertThat(result).bodyJson().extractingPath("$[*].sourceUrl").asArray()
                .containsExactly("https://archrepo.example.org", "");
        assertThat(result).bodyJson().extractingPath("$[0].imports[0]").convertTo(ImportStateDto.class)
                .isEqualTo(new ImportStateDto("MODEL", 42, true, NOW.minusSeconds(60), NOW.minusSeconds(50),
                        "REPLACED", null));
        assertThat(result).bodyJson().extractingPath("$[1].imports[1]").convertTo(ImportStateDto.class)
                .isEqualTo(new ImportStateDto("OPENAPI_SPEC", 0, false, null, null, null, null));
        for (int environment = 0; environment < 2; environment++) {
            assertThat(result).bodyJson().extractingPath("$[" + environment + "].imports[*].kind").asArray()
                    .containsExactly(Arrays.stream(ArchitectureImportKind.values()).map(Enum::name).toArray());
        }
    }

    /** The answer names what became of each environment, and that the ask does not survive a restart. */
    @Test
    void requestEveryImport_thenAcceptedNamingWhatBecameOfEachEnvironment() {
        when(architectureImportQueue.submit("abn")).thenReturn(Outcome.QUEUED);
        when(architectureImportQueue.submit("dev")).thenReturn(Outcome.ALREADY_ASKED_FOR);

        MvcTestResult result = mvc.perform(post(ArchitectureApiPaths.IMPORTS).with(withRoles(sitesRole("admin"))));

        assertThat(result).hasStatus(202).bodyJson().isStrictlyEqualTo("""
                {"environments":["abn"],"alreadyAskedFor":["dev"],"refused":[],"durable":false}""");
    }

    /**
     * 202 while an import of the environment is coming, queued now or already on its way. Only where nothing is
     * coming is the answer 429: the queue is full, and 202 would be a lie about what the operator waits for.
     */
    @ParameterizedTest
    @EnumSource(Outcome.class)
    void requestImport_thenTheStatusSaysWhetherAnImportIsComing(Outcome outcome) {
        when(architectureImportQueue.submit("abn")).thenReturn(outcome);

        MvcTestResult result = mvc.perform(post(ArchitectureApiPaths.ENVIRONMENT_IMPORTS, "abn")
                .with(withRoles(sitesRole("admin"))));

        assertThat(result).hasStatus(outcome == Outcome.REFUSED ? 429 : 202);
        assertThat(result).bodyJson().extractingPath("$.durable").isEqualTo(false);
    }

    /**
     * An environment nobody reads is a typo, and the typo is the likely reason for asking twice. Importing it
     * would take a lock, log a failure and puzzle whoever asked.
     */
    @Test
    void requestImport_whenTheEnvironmentIsNotConfigured_thenNotFoundAndNothingIsQueued() {
        assertThat(mvc.perform(post(ArchitectureApiPaths.ENVIRONMENT_IMPORTS, "an-environment-nobody-reads")
                .with(withRoles(sitesRole("admin"))))).hasStatus(404);

        verifyNoInteractions(architectureImportQueue);
    }

    @Test
    void requestEveryImport_whenNoArchitectureRepositoryIsConfigured_thenNotFound() {
        when(architectureImportJob.environments()).thenReturn(List.of());

        assertThat(mvc.perform(post(ArchitectureApiPaths.IMPORTS).with(withRoles(sitesRole("admin")))))
                .hasStatus(404);

        verifyNoInteractions(architectureImportQueue);
    }
}
