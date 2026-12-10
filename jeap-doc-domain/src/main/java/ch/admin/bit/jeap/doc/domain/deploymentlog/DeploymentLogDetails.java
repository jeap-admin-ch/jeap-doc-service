package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One deployment as the details page of a deployment reads it live, by the identifier the Deployment Log Service
 * gave it.
 * <p>
 * <b>Answered from what the deployment-log import stored, and never from the Deployment Log Service</b>: a page
 * asks on every view and must not depend on another service being up. A deployment the import stored is answered
 * the moment it is stored, without a site being rebuilt.
 * <p>
 * <b>Only where a site publishes the deployment log.</b> What is read here is open, and must not show what no
 * open site shows: without a site whose content source is published by the deployment-log import, nothing is
 * answered, whatever is stored.
 */
@Service
public class DeploymentLogDetails {

    private final DeploymentLogDeploymentRepository deployments;
    private final DeploymentLogPages pages;

    /** The sites the deployments are shown on. Sites are fixed while the service runs. */
    private final List<String> publishingSites;

    public DeploymentLogDetails(DeploymentLogDeploymentRepository deployments, DeploymentLogPages pages,
                                DocumentationSites sites, ContentSources contentSources) {
        this.deployments = deployments;
        this.pages = pages;
        this.publishingSites = sites.all().stream()
                .filter(site -> contentSources.of(site).publishedByTheDeploymentLogImport())
                .map(Site::id)
                .toList();
    }

    /**
     * @param externalId the identifier the Deployment Log Service gave the deployment, matched exactly
     * @return empty where no site publishes the deployment log, or no deployment of this identifier is stored
     */
    public Optional<Deployment> of(String externalId) {
        return shown(externalId).map(Shown::deployment);
    }

    /**
     * The deployment and where its details link into the site. The links are computed when asked, by the same
     * rules the site is written by, so a link may lead to a page the next build writes. They are read from the
     * stored deployment, and lead only to pages the site shows.
     *
     * @param externalId the identifier the Deployment Log Service gave the deployment, matched exactly
     * @return empty where no site publishes the deployment log, or no deployment of this identifier is stored
     */
    public Optional<Shown> shown(String externalId) {
        if (externalId == null || externalId.isBlank() || publishingSites.isEmpty()) {
            return Optional.empty();
        }
        return deployments.find(externalId).map(stored -> new Shown(new Deployment(stored.externalId(),
                stored.system(), stored.component(), stored.environment(), stored.startedAt()),
                pages.linksOf(stored)));
    }

    /** The only deployment fields published on an open site. */
    public record Deployment(String externalId, String system, String component, String environment, Instant startedAt) {
    }

    /** A deployment as its details page shows it, with its links into the site. */
    public record Shown(Deployment deployment, DeploymentLogLinks links) {
    }
}
