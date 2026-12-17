package ch.admin.bit.jeap.doc.domain;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.LocalDate;
import java.time.Period;

/**
 * How much of the deployment log the deployment pages show. One block for every site of the deployment log.
 * <p>
 * These limits only decide what is listed. Nothing is deleted because of them: every deployment the import
 * stored keeps its details, however old it is. Every period is counted back from the time of the build.
 */
@Data
@ConfigurationProperties("jeap.doc.deploymentlog.presentation")
public class DeploymentLogPresentationProperties {

    /** The longest period a list may cover. */
    static final Period LONGEST_PERIOD = Period.ofMonths(12);

    private static final String PREFIX = "jeap.doc.deploymentlog.presentation.";

    /** A fixed day to compare periods from: months and days are not comparable otherwise. */
    private static final LocalDate REFERENCE_DAY = LocalDate.of(2001, 1, 1);

    /**
     * The time window of every list and table. The current state on the system overview is shown however old
     * it is.
     */
    private Period maxAge = LONGEST_PERIOD;

    private History history = new History();
    private Overview overview = new Overview();
    private Flow flow = new Flow();
    private Issues issues = new Issues();
    private Changes changes = new Changes();
    private SystemOverview systemOverview = new SystemOverview();

    /** The deployment history of one system on one environment. */
    @Data
    public static class History {
        private int maxRows = 200;
    }

    /** The recent deployments of all systems on one environment. */
    @Data
    public static class Overview {
        private Period maxAge = Period.ofDays(7);
        private int maxRows = 200;
    }

    /** The version flows on a component page. */
    @Data
    public static class Flow {
        private int maxVersions = 15;
        private int maxDeploymentsPerVersion = 10;
    }

    /** The views of single Jira issues. */
    @Data
    public static class Issues {
        /** How many issues get a view, the most recently active first. */
        private int maxPages = 3000;
        /** How many deployments one view lists. */
        private int maxRows = 50;
    }

    /** The view of a Jira project. */
    @Data
    public static class Changes {
        /** How recently an issue must have been deployed to be listed on its project's view. */
        private Period activityPeriod = Period.ofDays(30);
        private int projectMaxRows = 500;
    }

    /** The current state of one system. */
    @Data
    public static class SystemOverview {
        private int maxComponentRows = 500;
        /**
         * Whether a component that runs on no environment keeps its row. Off, as the Confluence pages of the
         * Deployment Log Service list a system's components: only those with a code deployment somewhere. The
         * systems index also lists the components that only ever had configuration or infrastructure
         * deployments, such as infrastructure-as-code workspaces.
         */
        private boolean includeUndeployed = false;
    }

    /** Refuses values that cannot work, naming the property. */
    public void check() {
        checkPeriod("max-age", maxAge);
        checkPeriod("overview.max-age", overview.maxAge);
        checkPeriod("changes.activity-period", changes.activityPeriod);
        checkAtLeastOne("history.max-rows", history.maxRows);
        checkAtLeastOne("overview.max-rows", overview.maxRows);
        checkAtLeastOne("flow.max-versions", flow.maxVersions);
        checkAtLeastOne("flow.max-deployments-per-version", flow.maxDeploymentsPerVersion);
        checkAtLeastOne("issues.max-pages", issues.maxPages);
        checkAtLeastOne("issues.max-rows", issues.maxRows);
        checkAtLeastOne("changes.project-max-rows", changes.projectMaxRows);
        checkAtLeastOne("system-overview.max-component-rows", systemOverview.maxComponentRows);
    }

    private static void checkPeriod(String property, Period period) {
        if (period == null || period.isZero() || period.isNegative()
            || !REFERENCE_DAY.plus(period).isAfter(REFERENCE_DAY)) {
            throw new IllegalStateException("%s%s must be a positive period, but is %s."
                    .formatted(PREFIX, property, period));
        }
        if (REFERENCE_DAY.plus(period).isAfter(REFERENCE_DAY.plus(LONGEST_PERIOD))) {
            throw new IllegalStateException("%s%s must be at most %s, but is %s."
                    .formatted(PREFIX, property, LONGEST_PERIOD, period));
        }
    }

    private static void checkAtLeastOne(String property, int value) {
        if (value < 1) {
            throw new IllegalStateException("%s%s must be at least 1, but is %d."
                    .formatted(PREFIX, property, value));
        }
    }
}
