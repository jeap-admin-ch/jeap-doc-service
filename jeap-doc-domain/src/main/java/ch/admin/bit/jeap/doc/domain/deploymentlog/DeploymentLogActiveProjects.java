package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Jira projects the deployment site documents: those with an issue a deployment named within the activity
 * period of the changes ({@code changes.activity-period}, at most the site's {@code max-age}).
 * <p>
 * The Jira projects index lists every project a changelog has ever named, including the misspelt keys of old
 * commit messages. A project without a recent deployment would only add an empty view and a navigation entry, so
 * it is left out, as the Confluence pages of the Deployment Log Service leave it out.
 * <p>
 * The site plan and the partition both ask this one instance, so that a project has a part exactly when the plan
 * writes its pages.
 * <p>
 * <b>A project's issues are parsed again only when they changed.</b> The partition is asked several times for
 * every webhook call, and the index only grows. So the latest deployment of each project is kept with the tag of
 * the stored issues it was read from, and one query for the tags - without the content - says which projects to
 * read again.
 */
@Service
public class DeploymentLogActiveProjects {

    private final DeploymentLogResourceRepository resources;
    private final DeploymentLogResourceContent content;
    private final DeploymentLogPresentationProperties properties;
    private final Clock clock;
    private final Map<String, Latest> latestByProject = new ConcurrentHashMap<>();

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
        Map<String, String> tags = new HashMap<>();
        resources.findRefs(DeploymentLogResourceKind.JIRA_ISSUES).forEach(ref -> tags.put(ref.key(), ref.etag()));
        latestByProject.keySet().retainAll(tags.keySet());
        Instant since = since(now);
        return listed.stream()
                .filter(key -> tags.containsKey(key))
                .filter(key -> latestOf(key, tags.get(key)).map(latest -> !latest.isBefore(since)).orElse(false))
                .toList();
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

    /** When the latest deployment naming one of the project's issues started, from the cache while its tag holds. */
    private Optional<Instant> latestOf(String key, String tag) {
        Latest cached = latestByProject.get(key);
        if (cached != null && Objects.equals(cached.tag(), tag)) {
            return Optional.ofNullable(cached.startedAt());
        }
        Optional<DeploymentLogResource> stored = resources.find(DeploymentLogResourceKind.JIRA_ISSUES, key);
        Instant latest = stored.flatMap(resource -> content.jiraIssues(resource.content()))
                .map(DeploymentLogJiraIssues::issues)
                .orElse(List.of())
                .stream()
                .map(DeploymentLogActiveProjects::startOfLatest)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        // The tag of what was read, not of the listing: an import between the two must not be cached as the older.
        stored.ifPresent(resource -> latestByProject.put(key, new Latest(resource.etag(), latest)));
        return Optional.ofNullable(latest);
    }

    /**
     * The start of the day the period reaches back to. Whole days, so that a list does not change by the hour
     * while its data stands still: a part whose content did not move is not generated.
     */
    private Instant back(Instant from, Period period) {
        return from.atZone(clock.getZone()).truncatedTo(ChronoUnit.DAYS).minus(period).toInstant();
    }

    /** The latest deployment of a project's issues, null for none, as read from the stored issues of this tag. */
    private record Latest(String tag, Instant startedAt) {
    }
}
