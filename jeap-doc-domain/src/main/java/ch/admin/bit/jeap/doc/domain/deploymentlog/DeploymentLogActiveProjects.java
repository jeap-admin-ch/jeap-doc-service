package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.util.List;

/**
 * The Jira projects the deployment site documents: those with an issue a deployment named within the activity
 * period of the changes ({@code changes.activity-period}, at most the site's {@code max-age}).
 * <p>
 * The Jira projects index lists every project a changelog has ever named, including the misspelt keys of old
 * commit messages. A project without a recent deployment would only add an empty view and a navigation entry, so
 * it is left out, as the Confluence pages of the Deployment Log Service leave it out.
 * <p>
 * The site plan and the partition both ask this, so that a project has a part exactly when the plan writes its
 * pages. It reads the stored issues of every listed project, from the Doc Service's own database.
 */
public final class DeploymentLogActiveProjects {

    private final DeploymentLogResourceRepository resources;
    private final DeploymentLogResourceContent content;
    private final DeploymentLogPresentationProperties properties;
    private final Clock clock;

    public DeploymentLogActiveProjects(DeploymentLogResourceRepository resources,
                                       DeploymentLogResourceContent content,
                                       DeploymentLogPresentationProperties properties, Clock clock) {
        this.resources = resources;
        this.content = content;
        this.properties = properties;
        this.clock = clock;
    }

    /** The active projects as of now, in the order of the index. */
    public List<String> keys() {
        return keys(clock.instant());
    }

    /** The active projects as of the given time, in the order of the index. */
    public List<String> keys(Instant now) {
        List<String> listed = resources.find(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null)
                .flatMap(resource -> content.jiraProjects(resource.content()))
                .orElse(List.of());
        Instant since = since(now);
        return listed.stream().filter(key -> isActive(key, since)).toList();
    }

    /** When an issue must have been deployed last to count: the activity period, but never before the window. */
    public Instant since(Instant now) {
        Instant activity = back(now, properties.getChanges().getActivityPeriod());
        Instant window = back(now, properties.getMaxAge());
        return activity.isAfter(window) ? activity : window;
    }

    /** When the latest deployment of the issue started, or null where none is known. */
    static Instant startOfLatest(DeploymentLogJiraIssues.Issue issue) {
        return issue.latestDeployment() == null ? null : issue.latestDeployment().startedAt();
    }

    private boolean isActive(String key, Instant since) {
        return resources.find(DeploymentLogResourceKind.JIRA_ISSUES, key)
                .flatMap(resource -> content.jiraIssues(resource.content()))
                .map(DeploymentLogJiraIssues::issues)
                .orElse(List.of())
                .stream()
                .map(DeploymentLogActiveProjects::startOfLatest)
                .anyMatch(started -> started != null && !started.isBefore(since));
    }

    private Instant back(Instant from, Period period) {
        return from.atZone(clock.getZone()).minus(period).toInstant();
    }
}
