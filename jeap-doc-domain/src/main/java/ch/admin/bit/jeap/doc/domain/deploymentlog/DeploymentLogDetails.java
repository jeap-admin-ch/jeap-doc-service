package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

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
 * <p>
 * <b>Only the fields of {@link Deployment} are answered</b>: what the deployment pages of the Deployment Log
 * Service showed in Confluence. A field the Deployment Log Service adds is stored with the payload, but not
 * published until it is named here.
 */
@Service
public class DeploymentLogDetails {

    private final DeploymentLogDeploymentRepository deployments;
    private final DeploymentLogPages pages;
    private final DeploymentLogResourceContent content;

    /** The sites the deployments are shown on. Sites are fixed while the service runs. */
    private final List<String> publishingSites;

    public DeploymentLogDetails(DeploymentLogDeploymentRepository deployments, DeploymentLogPages pages,
                                DeploymentLogResourceContent content, DocumentationSites sites,
                                ContentSources contentSources) {
        this.deployments = deployments;
        this.pages = pages;
        this.content = content;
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
        return deployments.find(externalId).map(stored -> new Shown(
                content.details(stored.content()).orElseGet(() -> Deployment.keyedOnly(stored)),
                pages.linksOf(stored)));
    }

    /**
     * The deployment fields published on an open site. Each is null, or empty, where the Deployment Log Service
     * delivered none.
     *
     * @param kind      {@code DEPLOYMENT} or {@code UNDEPLOYMENT}
     * @param message   what the deployment's state says about it, such as why it failed
     * @param changelog null where the deployment has none
     */
    public record Deployment(String externalId, String kind, String state, String message, Instant startedAt,
                             Instant endedAt, String startedBy, String system, String component, String environment,
                             String sequence, List<String> deploymentTypes, Version version, Target target,
                             RemedyChange remedyChange, List<Link> links, List<Link> buildJobLinks,
                             Map<String, String> properties, Changelog changelog) {

        public Deployment {
            deploymentTypes = deploymentTypes == null ? List.of() : List.copyOf(deploymentTypes);
            links = links == null ? List.of() : List.copyOf(links);
            buildJobLinks = buildJobLinks == null ? List.of() : List.copyOf(buildJobLinks);
            // Sorted, so that the answer and its entity tag are the same on every instance and after a restart.
            properties = properties == null ? Map.of() : Collections.unmodifiableSortedMap(new TreeMap<>(properties));
        }

        /**
         * What the stored key columns say, for a payload that cannot be read: a defect the adapter logs, which
         * must not hide the deployment.
         */
        static Deployment keyedOnly(DeploymentLogDeployment stored) {
            return new Deployment(stored.externalId(), null, null, null, stored.startedAt(), null, null,
                    stored.system(), stored.component(), stored.environment(), null, null, null, null, null, null,
                    null, null, null);
        }
    }

    /** @param versionControlUrl where the version's commit is shown */
    public record Version(String name, String versionControlUrl, DeploymentUnit deploymentUnit) {
    }

    /** @param type such as {@code DOCKER_IMAGE} */
    public record DeploymentUnit(String type, String coordinates, String artifactRepositoryUrl) {
    }

    /** The platform deployed to. */
    public record Target(String type, String url, String details) {
    }

    /** @param url null where the Deployment Log Service has no link for it */
    public record RemedyChange(String id, String url) {
    }

    public record Link(String label, String url) {
    }

    /** @param comparedToVersion the version deployed before, which the changes are counted from */
    public record Changelog(String comment, String comparedToVersion, List<DeploymentLogJiraIssueLink> jiraIssues) {

        public Changelog {
            jiraIssues = jiraIssues == null ? List.of() : List.copyOf(jiraIssues);
        }
    }

    /** A deployment as its details page shows it, with its links into the site. */
    public record Shown(Deployment deployment, DeploymentLogLinks links) {
    }
}
