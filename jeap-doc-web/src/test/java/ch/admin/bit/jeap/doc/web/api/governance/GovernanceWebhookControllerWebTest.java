package ch.admin.bit.jeap.doc.web.api.governance;

import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * What the Governance Service's webhook call is answered with.
 * <p>
 * A slice, not a unit test: the binding of the body and the status codes only act on a request that goes
 * through Spring MVC. Who may call it is {@code ApiAuthorizationMatrixWebTest}'s. A repeated event ID is
 * answered 202 like a new one because the controller answers 202 whatever the webhook made of the call; that
 * the webhook ignores it is {@code GovernanceWebhookTest}'s. The contract with a real token is jeap-doc-test's
 * {@code WebhookContractsIT}.
 */
class GovernanceWebhookControllerWebTest extends WebSliceTestBase {

    @Test
    void notifyOfAScoringRun_thenAcceptedAndTheEventIdIsHandedOnOnOneLine() {
        assertThat(mvc.perform(post(GovernanceApiPaths.WEBHOOK)
                .with(withRoles(role(null, "governance-notifications", "write")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"eventId\":\"run\\r\\n42\",\"scoredAt\":\"2026-11-03T10:47:00Z\"}"))).hasStatus(202);

        verify(governanceWebhook).notifyOfAScoringRun("run__42");
    }

    /** The event ID is what a repeated delivery is recognized by, so a call without one cannot be taken. */
    @ParameterizedTest
    @ValueSource(strings = {"{\"scoredAt\":\"2026-11-03T10:47:00Z\"}", "{\"eventId\":\" \"}", "null"})
    void notifyOfAScoringRun_withoutAnEventId_thenBadRequest(String body) {
        assertThat(mvc.perform(post(GovernanceApiPaths.WEBHOOK)
                .with(withRoles(role(null, "governance-notifications", "write")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))).hasStatus(400);

        verifyNoInteractions(governanceWebhook);
    }
}
