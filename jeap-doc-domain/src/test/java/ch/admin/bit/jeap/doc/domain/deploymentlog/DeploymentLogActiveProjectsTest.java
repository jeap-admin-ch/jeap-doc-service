package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Which Jira projects the deployment site documents: those with an issue deployed within the activity period.
 * <p>
 * The partition asks several times for every webhook call, so a project's stored issues are read again only when
 * their tag changed.
 */
class DeploymentLogActiveProjectsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Europe/Zurich"));

    private final StoredDeploymentLog stored = spy(new StoredDeploymentLog());
    private final DeploymentLogActiveProjects active = new DeploymentLogActiveProjects(stored, stored,
            new DeploymentLogPresentationProperties(), CLOCK);

    @Test
    void keys_thenTheProjectsWithAnIssueDeployedWithinTheActivityPeriodInTheOrderOfTheIndex() {
        stored.jiraProjects("SHIP", "SHPI", "ORD", "NONE")
                .jiraIssues(issuesOf("SHIP", NOW.minus(Duration.ofDays(29))))
                .jiraIssues(issuesOf("SHPI", NOW.minus(Duration.ofDays(31))))
                .jiraIssues(issuesOf("ORD", NOW.minusSeconds(60)));

        assertThat(active.keys(NOW)).containsExactly("SHIP", "ORD");
    }

    @Test
    void keys_whenAProjectsIssuesHaveNoDeployment_thenItIsNotActive() {
        stored.jiraProjects("ORD").jiraIssues(new DeploymentLogJiraIssues("ORD", List.of(
                new DeploymentLogJiraIssues.Issue("ORD-1", null, null, null, null, List.of()))));

        assertThat(active.keys(NOW)).isEmpty();
    }

    /** Never earlier than the site's window, which a shorter max-age makes the stricter of the two. */
    @Test
    void since_thenTheActivityPeriodButNeverBeforeTheWindow() {
        DeploymentLogPresentationProperties properties = new DeploymentLogPresentationProperties();
        properties.setMaxAge(java.time.Period.ofDays(7));

        // Whole days: midnight in Zurich, 23:00 UTC the evening before.
        assertThat(active.since(NOW)).isEqualTo(Instant.parse("2026-11-09T23:00:00Z"));
        assertThat(new DeploymentLogActiveProjects(stored, stored, properties, CLOCK).since(NOW))
                .isEqualTo(Instant.parse("2026-12-02T23:00:00Z"));
    }

    @Test
    void keys_whenTheIssuesDidNotChange_thenTheyAreNotReadAgain() {
        stored.jiraProjects("SHIP", "ORD")
                .jiraIssues(issuesOf("SHIP", NOW.minusSeconds(60)))
                .jiraIssues(issuesOf("ORD", NOW.minus(Duration.ofDays(40))));
        active.keys(NOW);
        clearInvocations(stored);

        assertThat(active.keys(NOW)).containsExactly("SHIP");
        assertThat(active.keys(NOW)).containsExactly("SHIP");

        verify(stored, never()).find(DeploymentLogResourceKind.JIRA_ISSUES, "SHIP");
        verify(stored, never()).find(DeploymentLogResourceKind.JIRA_ISSUES, "ORD");
    }

    /** A deployment of an inactive project changes its issues, and so their tag: it is active at once. */
    @Test
    void keys_whenAProjectsIssuesChanged_thenTheyAreReadAgain() {
        stored.jiraProjects("SHIP", "ORD")
                .jiraIssues(issuesOf("SHIP", NOW.minusSeconds(60)))
                .jiraIssues(issuesOf("ORD", NOW.minus(Duration.ofDays(40))));
        assertThat(active.keys(NOW)).containsExactly("SHIP");
        clearInvocations(stored);

        stored.jiraIssues(issuesOf("ORD", NOW.minusSeconds(30)));

        assertThat(active.keys(NOW)).containsExactly("SHIP", "ORD");
        verify(stored, times(1)).find(DeploymentLogResourceKind.JIRA_ISSUES, "ORD");
        verify(stored, never()).find(DeploymentLogResourceKind.JIRA_ISSUES, "SHIP");
    }

    /** The cache keeps the latest deployment, not the verdict: the same issues turn inactive as time passes. */
    @Test
    void keys_whenTheLatestDeploymentAgesPastThePeriod_thenTheProjectTurnsInactiveWithoutARead() {
        stored.jiraProjects("SHIP").jiraIssues(issuesOf("SHIP", NOW.minus(Duration.ofDays(29))));
        assertThat(active.keys(NOW)).containsExactly("SHIP");
        clearInvocations(stored);

        assertThat(active.keys(NOW.plus(Duration.ofDays(2)))).isEmpty();
        verify(stored, never()).find(DeploymentLogResourceKind.JIRA_ISSUES, "SHIP");
    }

    private static DeploymentLogJiraIssues issuesOf(String project, Instant deployedAt) {
        return new DeploymentLogJiraIssues(project, List.of(
                new DeploymentLogJiraIssues.Issue(project + "-1", null, null, null,
                        new DeploymentLogJiraIssues.LatestDeployment(project + "-deployment", deployedAt), List.of()),
                new DeploymentLogJiraIssues.Issue(project + "-2", null, null, null, null, List.of())));
    }
}
