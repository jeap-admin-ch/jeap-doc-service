package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One webhook call of the Deployment Log Service, as this service reads it.
 *
 * @param eventId             what identifies a repeated delivery of the same call
 * @param type                {@code deployment-started}, {@code undeployment-started} or {@code deployment-finished}
 * @param day                 the day the deployment started on, as an ISO date
 * @param currentStateChanged whether the call changed what is deployed, so that the current state is read
 */
public record DeploymentLogNotification(String eventId, String type, String externalId, String etag, String day,
                                        String system, String component, String environment,
                                        List<String> jiraIssueKeys, boolean currentStateChanged) {

    public static final String DEPLOYMENT_STARTED = "deployment-started";
    public static final String UNDEPLOYMENT_STARTED = "undeployment-started";
    public static final String DEPLOYMENT_FINISHED = "deployment-finished";

    /** A Jira issue key: the project key, a dash and the number. */
    private static final Pattern ISSUE_KEY = Pattern.compile("([A-Za-z][A-Za-z0-9_]*)-\\d+");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");

    /**
     * What the call asks to be read, or empty when it cannot be mapped - an unknown type, or no deployment, day
     * or system. A call that cannot be mapped leads to a full import instead.
     */
    public Optional<DeploymentLogImportScope> scope() {
        if (!isKnownType() || !isReadableName(externalId) || !isReadableName(system)) {
            return Optional.empty();
        }
        Optional<LocalDate> startDay = parsedDay();
        if (startDay.isEmpty()) {
            return Optional.empty();
        }
        DeploymentLogImportScope.DeploymentNotice deployment =
                new DeploymentLogImportScope.DeploymentNotice(externalId, isBlank(etag) ? null : etag,
                        startDay.get());
        // The Jira issues only change once a deployment has finished: its status is what they report.
        Set<String> projects = DEPLOYMENT_FINISHED.equals(type) ? jiraProjects() : Set.of();
        return Optional.of(DeploymentLogImportScope.of(deployment, system, currentStateChanged, projects));
    }

    private boolean isKnownType() {
        return DEPLOYMENT_STARTED.equals(type) || UNDEPLOYMENT_STARTED.equals(type)
               || DEPLOYMENT_FINISHED.equals(type);
    }

    private static boolean isReadableName(String value) {
        return !isBlank(value) && !CONTROL.matcher(value).find();
    }

    static String forLog(String value) {
        return value == null ? null : CONTROL.matcher(value).replaceAll("_");
    }

    private Optional<LocalDate> parsedDay() {
        if (isBlank(day)) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(day.strip()));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    /** The projects of the issue keys, upper case. A value that is not an issue key is left out. */
    private Set<String> jiraProjects() {
        Set<String> projects = new TreeSet<>();
        if (jiraIssueKeys == null) {
            return projects;
        }
        for (String key : jiraIssueKeys) {
            if (key == null) {
                continue;
            }
            Matcher matcher = ISSUE_KEY.matcher(key.strip());
            if (matcher.matches()) {
                projects.add(matcher.group(1).toUpperCase(Locale.ROOT));
            }
        }
        return projects;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
