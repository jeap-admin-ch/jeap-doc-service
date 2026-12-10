package ch.admin.bit.jeap.doc.domain.deploymentlog;

/**
 * A Jira issue a deployment's changelog names.
 *
 * @param url the issue in Jira, null where the Deployment Log Service has no Jira configured
 */
public record DeploymentLogJiraIssueLink(String key, String url) {
}
