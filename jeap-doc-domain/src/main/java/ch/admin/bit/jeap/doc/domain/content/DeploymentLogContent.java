package ch.admin.bit.jeap.doc.domain.content;

import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SitePartition;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * The deployment log: a site of its own, shell only, generated from what the deployment-log import stores - no
 * system part, no upload, no structure template.
 * <p>
 * The architecture models do not decide its parts or when it is built. Its pages only link to the architecture
 * documentation where a model knows a component, and the hourly import builds the site whatever it imported, so
 * those links follow the models within the hour.
 */
@Component
@RequiredArgsConstructor
public class DeploymentLogContent implements ContentSource {

    public static final String SOURCE_ID = "deployment-log";

    private final SitePartition partition = new ShellOnlyPartition();

    private final DeploymentLogUpstream upstream;

    @Override
    public String id() {
        return SOURCE_ID;
    }

    @Override
    public SitePartition partition() {
        return partition;
    }

    @Override
    public boolean publishedByTheDeploymentLogImport() {
        return true;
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
