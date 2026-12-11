package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.util.Map;

/**
 * Where the details of one deployment link into the deployment site: root-relative paths of the site, each present
 * only where the site has the page.
 *
 * @param system         the system overview, null for a system the site does not document
 * @param component      the component's page, null where it has none
 * @param jiraIssuePages the views of the issues its changelog names, by issue key; an issue without a view is
 *                       left out
 */
public record DeploymentLogLinks(String system, String component, Map<String, String> jiraIssuePages) {

    /** No link: for details answered while the site's pages are not known. */
    public static final DeploymentLogLinks NONE = new DeploymentLogLinks(null, null, Map.of());

    public DeploymentLogLinks {
        jiraIssuePages = Map.copyOf(jiraIssuePages);
    }
}
