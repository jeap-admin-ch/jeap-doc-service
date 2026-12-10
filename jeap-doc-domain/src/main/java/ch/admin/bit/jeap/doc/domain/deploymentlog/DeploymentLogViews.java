package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments.Environment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.IssuePage;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedProject;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedSystem;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * What one page of the deployment site shows, after the display limits: the lists as they are written, and how
 * much each limit left out.
 */
public final class DeploymentLogViews {

    private DeploymentLogViews() {
    }

    /**
     * A list cut by a display limit.
     *
     * @param total how many entries there are within the period, the shown ones included
     */
    public record Listing<T>(List<T> shown, long total) {

        public Listing {
            shown = List.copyOf(shown);
            total = Math.max(total, shown.size());
        }

        /** How many entries the limit left out. */
        public long more() {
            return total - shown.size();
        }

        public boolean isCut() {
            return more() > 0;
        }
    }

    /**
     * The current state of one system: a row per component, a column per environment.
     *
     * @param environments the columns, in staging order
     */
    public record SystemOverview(PlannedSystem system, List<Environment> environments, Listing<Row> rows) {

        public SystemOverview {
            environments = List.copyOf(environments);
        }
    }

    /**
     * @param cells one per column, null where the component does not run on that environment
     */
    public record Row(String component, List<Cell> cells) {
    }

    /**
     * What runs on one environment, and how it compares with the next stage.
     *
     * @param deployedAt null where the Deployment Log Service did not say
     * @param drift      null where not known, and always on a development environment, which is not compared
     */
    public record Cell(String version, Instant deployedAt, String externalId, DeploymentLogDrift drift) {
    }

    /**
     * The version flows of one component.
     *
     * @param stages the stages its diagram shows, in staging order: those the version flows run between, and any
     *               other a shown deployment ran on
     */
    public record ComponentPage(PlannedSystem system, String component, Listing<VersionView> versions,
                                String versionFlowStart, String versionFlowEnd, List<String> stages) {

        public ComponentPage {
            stages = List.copyOf(stages);
        }
    }

    /**
     * One version and its deployments within the time window, the newest first.
     *
     * @param latency null where the version did not reach both stages of the version flows
     */
    public record VersionView(String name, Instant latestDeploymentAt, Duration latency,
                              List<DeploymentLogJiraIssueLink> jiraIssues,
                              Listing<DeploymentLogVersionFlows.Deployment> deployments) {

        public VersionView {
            jiraIssues = List.copyOf(jiraIssues);
        }
    }

    /** A Jira project: its active issues, those not yet productive first. */
    public record ProjectView(PlannedProject project, Listing<IssueRow> issues) {
    }

    /**
     * @param productive whether the issue's code reached a productive environment
     * @param page       null where the issue has no view
     */
    public record IssueRow(DeploymentLogJiraIssues.Issue issue, boolean productive, IssuePage page) {
    }

    /** The deployments naming one issue within the time window, the newest first. */
    public record IssueView(IssuePage page, DeploymentLogJiraIssues.Issue issue,
                            Listing<DeploymentLogEntry> deployments) {
    }

    /** One project's view and the views of its issues. */
    public record ProjectPages(ProjectView view, List<IssueView> issues) {

        public ProjectPages {
            issues = List.copyOf(issues);
        }
    }
}
