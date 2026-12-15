package ch.admin.bit.jeap.doc.web.uiapi.excerpts;

import ch.admin.bit.jeap.doc.domain.governance.GovernanceDailyScore;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceExcerpt;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceExcerpts;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * How the governance excerpt is answered. What it holds - the score, the last fourteen days, the rules a
 * component fails - and when it is empty is {@code GovernanceExcerptsTest}'s business; that a page reads it
 * without a token is {@code ExcerptBrowserIT}'s and {@code SecurityChainIT}'s.
 */
class GovernanceExcerptControllerTest {

    private static final String CONTEXT_PATH = "/docs";

    /** Every character a path segment could not carry past the firewall, which is why the name is a parameter. */
    private static final String ODD_NAME = "Orders/EU; 100% \\ done";

    private final GovernanceExcerpts excerpts = mock(GovernanceExcerpts.class);
    private final MockMvcTester mvc =
            MockMvcTester.of(new GovernanceExcerptController(excerpts, JsonMapper.builder().build()));

    @Test
    void get_thenTheExcerptWithItsLinksBelowTheContextPath() {
        when(excerpts.ofSystem("orders")).thenReturn(Optional.of(excerpt("orders", 86)));

        assertThat(excerptOf("orders"))
                .hasStatusOk()
                .hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .bodyJson().isEqualTo("""
                        {"system": "orders", "link": "/docs/site/governance/systems/orders/",
                         "rulesOverview": "/docs/site/governance/rules/", "scoredAt": "2026-10-22T08:45:21+02:00",
                         "score": 86, "trend": "STABLE",
                         "history": [{"day": "2026-10-21", "score": 84}, {"day": "2026-10-22", "score": 86}],
                         "components": [{
                           "name": "orders-api", "link": "/docs/site/governance/systems/orders/orders-api/",
                           "score": 78, "trend": "DOWN", "history": [], "compliant": 1, "pausedOrDisabled": 1,
                           "failingRules": [{
                             "ruleId": "signed-messages", "label": "Component Consumes Signed Messages",
                             "comment": "Signature is not enforced for consumption", "details": ["topic a"],
                             "since": "2026-10-20T08:00:00+02:00",
                             "link": "/docs/site/governance/rules/signed-messages/"}]}]}
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void get_thenAWeakTagThatAnswersARevalidationWithNotModifiedUntilTheExcerptChanges() {
        when(excerpts.ofSystem("orders")).thenReturn(Optional.of(excerpt("orders", 86)));
        String tag = excerptOf("orders").getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(tag).startsWith("W/\"sha256:");

        assertThat(revalidated("orders", tag)).hasStatus(304).hasHeader(HttpHeaders.ETAG, tag).body().isEmpty();

        // A new scoring run changes the answer at once - no page is rebuilt for it.
        when(excerpts.ofSystem("orders")).thenReturn(Optional.of(excerpt("orders", 90)));
        assertThat(revalidated("orders", tag)).hasStatusOk()
                .bodyJson().extractingPath("$.score").isEqualTo(90);
    }

    @Test
    void get_whenTheNameHoldsWhatAPathSegmentCannot_thenItReachesTheExcerptsAsItIs() {
        when(excerpts.ofSystem(ODD_NAME)).thenReturn(Optional.of(excerpt(ODD_NAME, 70)));

        assertThat(excerptOf(ODD_NAME)).hasStatusOk()
                .bodyJson().extractingPath("$.system").isEqualTo(ODD_NAME);
    }

    /** A system not scored, and a request naming none, are nothing to show rather than an error. */
    @Test
    void get_whenThereIsNothingToShow_thenNoContent() {
        when(excerpts.ofSystem(any())).thenReturn(Optional.empty());

        assertThat(excerptOf("unknown")).hasStatus(204).hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .body().isEmpty();
        assertThat(mvc.get().uri(UiApiPaths.GOVERNANCE_EXCERPT)).hasStatus(204);
    }

    private MvcTestResult excerptOf(String system) {
        return mvc.get().uri(CONTEXT_PATH + UiApiPaths.GOVERNANCE_EXCERPT).contextPath(CONTEXT_PATH)
                .queryParam("system", system).exchange();
    }

    private MvcTestResult revalidated(String system, String tag) {
        return mvc.get().uri(CONTEXT_PATH + UiApiPaths.GOVERNANCE_EXCERPT).contextPath(CONTEXT_PATH)
                .queryParam("system", system).header(HttpHeaders.IF_NONE_MATCH, tag).exchange();
    }

    private static GovernanceExcerpt excerpt(String system, int score) {
        return new GovernanceExcerpt(system, "/site/governance/systems/orders/", "/site/governance/rules/",
                OffsetDateTime.parse("2026-10-22T08:45:21+02:00"), score, "STABLE",
                List.of(new GovernanceDailyScore(LocalDate.parse("2026-10-21"), 84),
                        new GovernanceDailyScore(LocalDate.parse("2026-10-22"), score)),
                List.of(new GovernanceExcerpt.Component("orders-api", "/site/governance/systems/orders/orders-api/",
                        78, "DOWN", List.of(), 1, 1,
                        List.of(new GovernanceExcerpt.FailingRule("signed-messages",
                                "Component Consumes Signed Messages", "Signature is not enforced for consumption",
                                List.of("topic a"), OffsetDateTime.parse("2026-10-20T08:00:00+02:00"),
                                "/site/governance/rules/signed-messages/")))));
    }
}
