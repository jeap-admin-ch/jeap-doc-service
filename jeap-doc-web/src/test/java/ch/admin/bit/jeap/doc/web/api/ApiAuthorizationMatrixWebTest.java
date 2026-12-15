package ch.admin.bit.jeap.doc.web.api;

import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import ch.admin.bit.jeap.security.resource.semanticAuthentication.SemanticApplicationRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Who may call the administration, the history and the webhooks: one row per endpoint and role that matters.
 * <p>
 * A slice, not a unit test: {@code @PreAuthorize} only acts on a call through the Spring proxy, and the semantic
 * {@code hasRole(...)} of the jEAP security starter only resolves in a context. The permit-all chain of the jEAP
 * test starter stands in for the bearer-token chain, so the roles of the token decide; a call without a token is
 * {@code SecurityChainIT}'s, and the upload, validation and removal endpoints have matrices of their own.
 * <p>
 * A refused call reaches no domain service. An allowed one only has to get past the check: what it answers
 * then is the controller tests'.
 */
class ApiAuthorizationMatrixWebTest extends WebSliceTestBase {

    private static final String GOVERNANCE_SITE = "/api/sites/governance";
    private static final String DEPLOYMENT_LOG_CALL = """
            {"eventId":"event-1","type":"deployment-finished","system":"orders"}""";
    private static final String SCORING_RUN_CALL = """
            {"eventId":"event-1","scoredAt":"2026-11-03T10:47:00Z"}""";

    @ParameterizedTest(name = "{0} {1} as {2}: allowed {4}")
    @MethodSource("calls")
    void aCall_isAllowedOnlyWithTheRoleItsEndpointNeeds(HttpMethod method, String path, String asWho,
                                                        SemanticApplicationRole role, boolean allowed,
                                                        String body) {
        MvcTestResult result = mvc.perform(request(method, path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(withRoles(role)));

        if (allowed) {
            assertThat(result.getResponse().getStatus()).as("status").isNotIn(401, 403);
        } else {
            assertThat(result).hasStatus(403);
            // Not the import pickup: it is a lifecycle bean the context itself calls. The import status is asked
            // first on that path anyway.
            verifyNoInteractions(sites, siteStatus, parts, buildTrigger, departedParts, architectureImportJob,
                    architectureImportQueue, displayReads, architectureModel, deploymentLogWebhook,
                    deploymentLogImportStatus, governanceWebhook);
        }
    }

    static Stream<Arguments> calls() {
        SemanticApplicationRole sitesRead = sitesRole("read");
        SemanticApplicationRole sitesAdmin = sitesRole("admin");
        // Granted per system, while a site carries the documentation of every system on it.
        SemanticApplicationRole uploads = uploadsRole(SYSTEM_NAME, "write");
        SemanticApplicationRole docsRead = role(null, "docs", "read");
        SemanticApplicationRole governanceWrite = role(null, "governance-notifications", "write");
        SemanticApplicationRole deploymentLogWrite = role(null, "deployment-log-notifications", "write");
        SemanticApplicationRole deploymentLogRead = role(null, "deployment-log-notifications", "read");
        HttpMethod get = HttpMethod.GET;
        HttpMethod post = HttpMethod.POST;
        HttpMethod delete = HttpMethod.DELETE;
        String partBuilds = GOVERNANCE_SITE + "/parts/shell/builds";
        return Stream.of(
                // Reading what the sites have been doing is its own operation: administering does not imply it.
                call(get, "/api/sites", "sites admin", sitesAdmin, false),
                call(get, "/api/sites", "uploads", uploads, false),
                call(get, "/api/sites", "docs read", docsRead, false),
                call(get, "/api/sites", "sites read", sitesRead, true),
                call(get, GOVERNANCE_SITE, "sites read", sitesRead, true),
                call(get, GOVERNANCE_SITE + "/builds", "sites admin", sitesAdmin, false),
                call(get, GOVERNANCE_SITE + "/builds", "uploads", uploads, false),
                call(get, GOVERNANCE_SITE + "/builds", "sites read", sitesRead, true),
                call(get, GOVERNANCE_SITE + "/builds/1", "sites read", sitesRead, true),
                call(get, GOVERNANCE_SITE + "/parts", "sites read", sitesRead, true),
                call(get, partBuilds, "sites admin", sitesAdmin, false),
                call(get, partBuilds, "sites read", sitesRead, true),
                // Reading is not setting the generator off, and a build republishes every system of the site.
                call(post, GOVERNANCE_SITE + "/builds", "sites read", sitesRead, false),
                call(post, GOVERNANCE_SITE + "/builds", "uploads", uploads, false),
                call(post, GOVERNANCE_SITE + "/builds", "sites admin", sitesAdmin, true),
                call(post, partBuilds, "sites read", sitesRead, false),
                call(post, GOVERNANCE_SITE + "/parts/system-" + SYSTEM_NAME + "/builds", "uploads of that system",
                        uploads, false),
                call(post, partBuilds, "sites admin", sitesAdmin, true),
                call(delete, GOVERNANCE_SITE + "/parts/system-gone", "sites read", sitesRead, false),
                call(delete, GOVERNANCE_SITE + "/parts/system-gone", "sites admin", sitesAdmin, true),
                // Asking for an import is administering the documentation.
                call(get, "/api/architecture/environments", "sites read", sitesRead, true),
                call(post, "/api/architecture/imports", "sites read", sitesRead, false),
                call(post, "/api/architecture/imports", "sites admin", sitesAdmin, true),
                call(post, "/api/architecture/environments/abn/imports", "sites read", sitesRead, false),
                call(post, "/api/architecture/environments/abn/imports", "sites admin", sitesAdmin, true),
                // Each webhook has a resource of its own: no other role opens it, not even the other webhook's.
                call(post, "/api/deployment-log/webhook", "sites admin", sitesAdmin, false, DEPLOYMENT_LOG_CALL),
                call(post, "/api/deployment-log/webhook", "governance notifications", governanceWrite, false,
                        DEPLOYMENT_LOG_CALL),
                call(post, "/api/deployment-log/webhook", "deployment-log read", deploymentLogRead, false,
                        DEPLOYMENT_LOG_CALL),
                call(post, "/api/deployment-log/webhook", "deployment-log notifications", deploymentLogWrite,
                        true, DEPLOYMENT_LOG_CALL),
                call(get, "/api/deployment-log/imports", "sites read", sitesRead, true),
                call(post, "/api/deployment-log/imports", "sites read", sitesRead, false),
                call(post, "/api/deployment-log/imports", "sites admin", sitesAdmin, true),
                call(post, "/api/governance/webhook", "sites admin", sitesAdmin, false, SCORING_RUN_CALL),
                call(post, "/api/governance/webhook", "sites read", sitesRead, false, SCORING_RUN_CALL),
                call(post, "/api/governance/webhook", "deployment-log notifications", deploymentLogWrite, false,
                        SCORING_RUN_CALL),
                call(post, "/api/governance/webhook", "governance notifications", governanceWrite, true,
                        SCORING_RUN_CALL));
    }

    private static Arguments call(HttpMethod method, String path, String asWho, SemanticApplicationRole role,
                                  boolean allowed) {
        return call(method, path, asWho, role, allowed, "{}");
    }

    private static Arguments call(HttpMethod method, String path, String asWho, SemanticApplicationRole role,
                                  boolean allowed, String body) {
        return Arguments.of(method, path, asWho, role, allowed, body);
    }
}
