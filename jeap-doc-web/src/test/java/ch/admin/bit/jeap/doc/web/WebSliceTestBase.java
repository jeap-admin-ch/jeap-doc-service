package ch.admin.bit.jeap.doc.web;

import ch.admin.bit.jeap.doc.domain.DepartedParts;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationParts;
import ch.admin.bit.jeap.doc.domain.DocumentationProvenance;
import ch.admin.bit.jeap.doc.domain.DocumentationSiteStatus;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportJob;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportQueue;
import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentationRemoval;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentExcerpts;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogStages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportPickup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportStatus;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogWebhook;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceExcerpts;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceWebhook;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.DisplayReads;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUploadService;
import ch.admin.bit.jeap.doc.domain.upload.SiteUploadRules;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureValidation;
import ch.admin.bit.jeap.security.resource.semanticAuthentication.SemanticApplicationRole;
import ch.admin.bit.jeap.security.test.resource.JeapAuthenticationTestTokenBuilder;
import ch.admin.bit.jeap.security.test.resource.configuration.PermitAllWebSecurityConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Clock;
import java.time.Instant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * The web layer of the doc service alone: every controller, its interceptors and exception handlers, and the
 * semantic method security of the jEAP security starter, with the domain services below mocked.
 * <p>
 * <b>Every web slice test extends this class and declares no mocks of its own</b>, so that they all run in one
 * cached context. A controller that needs a further collaborator gets its mock here.
 * <p>
 * The jEAP test starter's permit-all chain replaces the service's bearer-token chains, so the token a test puts on
 * the request is what {@code @PreAuthorize} decides on. That a request without a token is refused is a matter of
 * the real chains, which only the integration tests run.
 */
@WebMvcTest(includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
        // package-private, so it cannot be named as a class here
        pattern = "ch\\.admin\\.bit\\.jeap\\.doc\\.web\\.api\\.upload\\.docs\\.PathTreeReader"))
@ImportAutoConfiguration(PermitAllWebSecurityConfiguration.class)
@Import(WebSliceConfiguration.class)
public abstract class WebSliceTestBase {

    protected static final String SYSTEM_NAME = "jeapdoc";

    /** The time {@link Clock} answers in every slice test. */
    protected static final Instant NOW = Instant.parse("2026-08-21T09:00:00Z");

    @Autowired
    protected MockMvcTester mvc;

    @MockitoBean
    protected DocumentationUploadService uploadService;
    @MockitoBean
    protected StructureValidation structureValidation;
    @MockitoBean
    protected SiteUploadRules siteUploadRules;
    @MockitoBean
    protected CustomDocumentationRemoval removal;
    @MockitoBean
    protected DocumentationSites sites;
    @MockitoBean
    protected DocumentationSiteStatus siteStatus;
    @MockitoBean
    protected DocumentationParts parts;
    @MockitoBean
    protected DocumentationBuildTrigger buildTrigger;
    @MockitoBean
    protected DepartedParts departedParts;
    @MockitoBean
    protected DocumentationProvenance provenance;
    @MockitoBean
    protected ComponentSightings componentSightings;
    @MockitoBean
    protected ArchitectureImportJob architectureImportJob;
    @MockitoBean
    protected ArchitectureImportQueue architectureImportQueue;
    @MockitoBean
    protected ArchitectureModelSource architectureModel;
    @MockitoBean
    protected DisplayReads displayReads;
    @MockitoBean
    protected DeploymentLogWebhook deploymentLogWebhook;
    @MockitoBean
    protected DeploymentLogImportStatus deploymentLogImportStatus;
    @MockitoBean
    protected DeploymentLogImportPickup deploymentLogImportPickup;
    @MockitoBean
    protected DeploymentLogDetails deploymentLogDetails;
    @MockitoBean
    protected DeploymentLogStages deploymentLogStages;
    @MockitoBean
    protected DeploymentExcerpts deploymentExcerpts;
    @MockitoBean
    protected GovernanceWebhook governanceWebhook;
    @MockitoBean
    protected GovernanceExcerpts governanceExcerpts;

    /** The request carrying a jEAP token with the given roles. */
    protected static RequestPostProcessor withRoles(SemanticApplicationRole... roles) {
        return authentication(JeapAuthenticationTestTokenBuilder.create().withUserRoles(roles).build());
    }

    /** A role on the uploads of one system; the system is carried in the tenant part. */
    protected static SemanticApplicationRole uploadsRole(String tenantSystem, String operation) {
        return role(tenantSystem, "uploads", operation);
    }

    /** A role uploading a static site's tree; the site is carried in the tenant part, none covers every site. */
    protected static SemanticApplicationRole siteUploadsRole(String tenantSite) {
        return role(tenantSite, "site-uploads", "write");
    }

    /** A role on the documentation sites, independent of a single system. */
    protected static SemanticApplicationRole sitesRole(String operation) {
        return role(null, "sites", operation);
    }

    protected static SemanticApplicationRole role(String tenant, String resource, String operation) {
        return SemanticApplicationRole.builder()
                .system(SYSTEM_NAME)
                .tenant(tenant)
                .resource(resource)
                .operation(operation)
                .build();
    }
}
