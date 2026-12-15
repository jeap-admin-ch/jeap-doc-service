package ch.admin.bit.jeap.doc.web.uiapi.excerpts;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentExcerpt;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentExcerpts;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * How the deployment excerpt is answered. Which components, versions and deployments it holds, and when it is
 * empty, is {@code DeploymentExcerptsTest}'s business; that a page reads it without a token is
 * {@code ExcerptBrowserIT}'s and {@code SecurityChainIT}'s.
 */
class DeploymentExcerptControllerTest {

    private static final String CONTEXT_PATH = "/docs";

    private final DeploymentExcerpts excerpts = mock(DeploymentExcerpts.class);
    private final MockMvcTester mvc =
            MockMvcTester.of(new DeploymentExcerptController(excerpts, JsonMapper.builder().build()));

    @Test
    void get_thenTheExcerptWithItsLinksBelowTheContextPath() {
        when(excerpts.ofComponents(List.of("orders-api", "shipping-api"))).thenReturn(Optional.of(excerpt("FAILURE")));

        assertThat(excerptOf("orders-api", "shipping-api"))
                .hasStatusOk()
                .hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .bodyJson().isEqualTo("""
                        {"components": [{
                          "name": "orders-api",
                          "system": {"name": "orders", "link": "/docs/site/deployments/systems/orders/"},
                          "link": "/docs/site/deployments/systems/orders/components/orders-api/",
                          "current": [{"environment": "PROD", "version": "2.4.0",
                                       "deployedAt": "2001-03-04T11:00:00+01:00", "state": "SUCCESS",
                                       "details": "/docs/site/deployments/deployment/?id=orders-api-PROD-1"}],
                          "lastDeployments": [
                            {"environment": "PROD", "version": "2.5.0", "startedAt": "2001-03-04T12:00:00+01:00",
                             "state": "FAILURE", "undeployment": false,
                             "details": "/docs/site/deployments/deployment/?id=orders-api-PROD-2"},
                            {"environment": "PROD", "version": "2.4.0", "startedAt": "2001-03-04T11:00:00+01:00",
                             "state": "SUCCESS", "undeployment": false, "details": null}]}]}
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void get_thenAWeakTagThatAnswersARevalidationWithNotModifiedUntilTheExcerptChanges() {
        when(excerpts.ofComponents(List.of("orders-api"))).thenReturn(Optional.of(excerpt("FAILURE")));
        String tag = excerptOf("orders-api").getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(tag).startsWith("W/\"sha256:");

        assertThat(revalidated(tag, "orders-api")).hasStatus(304).body().isEmpty();

        when(excerpts.ofComponents(List.of("orders-api"))).thenReturn(Optional.of(excerpt("STARTED")));
        MvcTestResult changed = revalidated(tag, "orders-api");
        assertThat(changed).hasStatusOk()
                .bodyJson().extractingPath("$.components[0].lastDeployments[0].state").isEqualTo("STARTED");
        assertThat(changed.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(tag);
    }

    @Test
    void get_whenThereIsNothingToShow_thenNoContentRatherThanAnError() {
        when(excerpts.ofComponents(any())).thenReturn(Optional.empty());

        assertThat(excerptOf("shipping-api"))
                .hasStatus(204)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .body().isEmpty();
    }

    /** No page sends either request, so they are refused before anything is read. */
    @ParameterizedTest
    @CsvSource({
            "0,   Name at least one component.",
            "101, Name at most 100 components."})
    void get_withoutAComponentOrWithTooMany_thenABadRequestAsAProblemDocument(int count, String detail) {
        String[] names = IntStream.range(0, count).mapToObj(index -> "component-" + index).toArray(String[]::new);

        assertThat(excerptOf(names))
                .hasStatus(400)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                .bodyJson().isEqualTo("""
                        {"type": "about:blank", "title": "Bad Request", "status": 400, "detail": "%s",
                         "instance": "%s"}
                        """.formatted(detail, CONTEXT_PATH + UiApiPaths.DEPLOYMENT_EXCERPT), JsonCompareMode.STRICT);
        verifyNoInteractions(excerpts);
    }

    private MvcTestResult excerptOf(String... components) {
        return mvc.get().uri(CONTEXT_PATH + UiApiPaths.DEPLOYMENT_EXCERPT).contextPath(CONTEXT_PATH)
                .queryParam("component", components).exchange();
    }

    private MvcTestResult revalidated(String tag, String... components) {
        return mvc.get().uri(CONTEXT_PATH + UiApiPaths.DEPLOYMENT_EXCERPT).contextPath(CONTEXT_PATH)
                .queryParam("component", components).header(HttpHeaders.IF_NONE_MATCH, tag).exchange();
    }

    private static DeploymentExcerpt excerpt(String stateOfTheLatest) {
        OffsetDateTime deployed = OffsetDateTime.parse("2001-03-04T11:00:00+01:00");
        return new DeploymentExcerpt(List.of(new DeploymentExcerpt.Component("orders-api",
                new DeploymentExcerpt.SystemLink("orders", "/site/deployments/systems/orders/"),
                "/site/deployments/systems/orders/components/orders-api/",
                List.of(new DeploymentExcerpt.Current("PROD", "2.4.0", deployed, "SUCCESS",
                        "/site/deployments/deployment/?id=orders-api-PROD-1")),
                List.of(new DeploymentExcerpt.Deployment("PROD", "2.5.0", deployed.plusHours(1), stateOfTheLatest,
                                false, "/site/deployments/deployment/?id=orders-api-PROD-2"),
                        new DeploymentExcerpt.Deployment("PROD", "2.4.0", deployed, "SUCCESS", false, null)))));
    }
}
