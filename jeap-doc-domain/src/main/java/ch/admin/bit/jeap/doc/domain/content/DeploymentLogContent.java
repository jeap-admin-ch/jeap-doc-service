package ch.admin.bit.jeap.doc.domain.content;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActiveProjects;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportScope;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPartition;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The deployment log: a site of its own, generated from what the deployment-log import stores - no upload and no
 * structure template. It is built in parts, a shell and a part per system and per Jira project, so that a
 * deployment rebuilds the pages it changed and not the whole site ({@link DeploymentLogPartition}).
 * <p>
 * The architecture models do not decide its parts or when it is built. Its pages only link to the architecture
 * documentation where a model knows a component, and the hourly import builds the site whatever it imported, so
 * those links follow the models within the hour.
 */
@Component
public class DeploymentLogContent implements ContentSource {

    public static final String SOURCE_ID = "deployment-log";

    private final DeploymentLogPartition partition;

    private final DeploymentLogUpstream upstream;

    public DeploymentLogContent(DeploymentLogUpstream upstream, DeploymentLogResourceRepository resources,
                                DeploymentLogResourceContent content, DeploymentLogPresentationProperties properties,
                                Clock clock) {
        this.upstream = upstream;
        this.partition = new DeploymentLogPartition(resources, content,
                new DeploymentLogActiveProjects(resources, content, properties, clock));
    }

    @Override
    public String id() {
        return SOURCE_ID;
    }

    @Override
    public DeploymentLogPartition partition() {
        return partition;
    }

    @Override
    public boolean publishedByTheDeploymentLogImport() {
        return true;
    }

    /**
     * The shell, and the parts of the systems and Jira projects the webhook calls named. A deployment changes its
     * system's pages, the pages of the Jira projects its changelog names and the shell's lists, and no other page.
     * A system or project the indexes do not list yet has no part: the hourly import reads the indexes and asks for
     * every part.
     */
    @Override
    public List<SitePart> partsChangedBy(Site site, DeploymentLogImportScope scope) {
        Set<String> systems = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        systems.addAll(scope.versionFlowSystems());
        systems.addAll(scope.currentStateSystems());
        List<SitePart> parts = new ArrayList<>();
        parts.add(partition.shellOf(site));
        parts.addAll(partition.partsNaming(site, systems, scope.jiraProjects()));
        return List.copyOf(parts);
    }

    /**
     * A site of this content without a configured Deployment Log Service would never be generated, since the
     * import is its only trigger. Environments are refused: the deployment log is one tree for every stage.
     */
    @Override
    public void check(Site site) {
        if (site.perEnvironment()) {
            throw new IllegalStateException(("The site '%s' has content: %s and environments. The deployment "
                    + "site is one tree; set per-environment: false.").formatted(site.id(), SOURCE_ID));
        }
        if (!upstream.isConfigured()) {
            throw new IllegalStateException(("The site '%s' has content: %s and no Deployment Log Service is "
                    + "configured. Configure jeap.doc.deploymentlog.url and "
                    + "jeap.doc.deploymentlog.client-registration, or give the site another content.")
                    .formatted(site.id(), SOURCE_ID));
        }
    }
}
