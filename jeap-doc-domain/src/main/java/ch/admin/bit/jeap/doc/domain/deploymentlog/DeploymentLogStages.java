package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Listing;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * The recent deployments of all systems on one environment, as a stage page of the deployment site reads them
 * live.
 * <p>
 * <b>Read rather than generated</b>, because every deployment changes the list: a stage page that carried it was
 * generated again for every deployment, and with it the shell of the site. The page now carries only a
 * placeholder, and the shell changes when the systems, the stages or the Jira projects do.
 * <p>
 * <b>Answered from what the deployment-log import stored, and never from the Deployment Log Service</b>, like the
 * details of a deployment ({@link DeploymentLogDetails}). And <b>only where a site publishes the deployment
 * log</b>: what is read here is open, and must not show what no open site shows.
 * <p>
 * The period and the row maximum are the ones the generated list had: {@code presentation.overview}, within the
 * site's time window ({@link DeploymentLogPages#stageSince}).
 */
@Slf4j
@Service
public class DeploymentLogStages {

    private final DeploymentLogPages pages;
    private final DeploymentLogLinkLookups links;
    private final Clock clock;

    /** Whether any site shows the deployment log. Sites are fixed while the service runs. */
    private final boolean shown;

    public DeploymentLogStages(DeploymentLogPages pages, DeploymentLogLinkLookups links, DocumentationSites sites,
                               ContentSources contentSources, Clock clock) {
        this.pages = pages;
        this.links = links;
        this.clock = clock;
        this.shown = sites.all().stream().map(contentSources::of)
                .anyMatch(source -> source.publishedByTheDeploymentLogImport());
    }

    /**
     * @param environment the environment's name, ignoring case
     * @return empty where no site publishes the deployment log, or the Deployment Log Service lists no environment
     *         of this name
     */
    public Optional<Stage> of(String environment) {
        if (!shown) {
            return Optional.empty();
        }
        return pages.stage(environment, clock.instant()).map(listing -> stageOf(environment, listing));
    }

    private Stage stageOf(String environment, Listing<DeploymentLogEntry> listing) {
        Optional<DeploymentLogLinkLookup> lookup = lookup();
        List<Row> rows = listing.shown().stream()
                .map(entry -> new Row(entry, lookup
                        .map(found -> found.linksOf(entry.system(), entry.component(), List.of()))
                        .orElse(DeploymentLogLinks.NONE)))
                .toList();
        return new Stage(environment.strip(), listing.total(), rows);
    }

    /**
     * The links of the newest publication: a row links only to a page the site has. Before the site is first
     * published, or where they cannot be read, there are none, and the rows are answered without them.
     */
    private Optional<DeploymentLogLinkLookup> lookup() {
        try {
            return links.current();
        } catch (RuntimeException e) {
            log.warn("The links of a stage could not be read; it is answered without them: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * @param environment the environment as it was asked for
     * @param total       how many deployments the period has, of which {@code deployments} are the newest
     */
    public record Stage(String environment, long total, List<Row> deployments) {

        public Stage {
            deployments = List.copyOf(deployments);
        }
    }

    /** One deployment of the list, and the pages of the site its system and its component have. */
    public record Row(DeploymentLogEntry deployment, DeploymentLogLinks links) {
    }
}
