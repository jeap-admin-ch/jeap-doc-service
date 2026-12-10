package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.util.List;

/**
 * Every issue of one Jira project that deployments name, with how far its code got.
 */
public record DeploymentLogJiraIssues(String project, List<Issue> issues) {

    public DeploymentLogJiraIssues {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    /**
     * @param url              the issue in Jira, null where the Deployment Log Service has no Jira configured
     * @param reached          the highest stage a code deployment naming the issue succeeded on, null for none
     * @param failedHigher     the highest stage above it one failed on, null for none
     * @param latestDeployment null where the Deployment Log Service named none
     * @param deployments      every deployment naming the issue, by external ID, the oldest first
     */
    public record Issue(String key, String url, String reached, String failedHigher,
                        LatestDeployment latestDeployment, List<String> deployments) {

        public Issue {
            deployments = deployments == null ? List.of() : List.copyOf(deployments);
        }
    }

    public record LatestDeployment(String externalId, Instant startedAt) {
    }
}
