package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Every version of every component of one system that a code deployment brought to a stage of the version flows,
 * with its deployments there.
 */
public record DeploymentLogVersionFlows(String system, List<Component> components) {

    public DeploymentLogVersionFlows {
        components = components == null ? List.of() : List.copyOf(components);
    }

    public record Component(String name, List<Version> versions) {

        public Component {
            versions = versions == null ? List.of() : List.copyOf(versions);
        }
    }

    /**
     * @param latency     null until the version reached both the start and the end stage
     * @param deployments the latest first
     */
    public record Version(String name, Instant latestDeploymentAt, Duration latency,
                          List<DeploymentLogJiraIssueLink> jiraIssues, List<Deployment> deployments) {

        public Version {
            jiraIssues = jiraIssues == null ? List.of() : List.copyOf(jiraIssues);
            deployments = deployments == null ? List.of() : List.copyOf(deployments);
        }
    }

    /**
     * @param stagingType null for a deployment that was not classified
     */
    public record Deployment(String externalId, String environment, Instant startedAt, String state,
                             String stagingType, List<String> finalDeploymentEnvironments) {

        public Deployment {
            finalDeploymentEnvironments = finalDeploymentEnvironments == null ? List.of()
                    : List.copyOf(finalDeploymentEnvironments);
        }
    }
}
