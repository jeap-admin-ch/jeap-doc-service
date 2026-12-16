package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * The plan of the deployment site for a build of one of its parts: computed once and reused by the parts built
 * after it, on this instance.
 * <p>
 * <b>Reused while no deployment-log import has ended since it was computed</b>: only an import changes what the
 * plan is read from. Whether one has is told by when each run of the import last ended, which the import stores
 * before it asks for builds. So a build that serves an import's request always gets a fresh plan. The times are
 * compared for equality, not against this instance's clock, so the clocks of two instances need not agree.
 * <p>
 * <b>And for at most {@link #MAX_AGE}.</b> Every period of the plan is counted back from when it was computed, so
 * a reused plan lags the clock by its age. The bound keeps the lag well below the hour after which the hourly
 * import refreshes the plan in any case, and below the shortest period a list counts back. It also bounds how long
 * a plan is reused after an import that ended without recording it, as when its instance stopped.
 * <p>
 * One plan at a time: the parts built in parallel on this instance wait for the one being computed rather than
 * computing the same one again. Other instances hold plans of their own.
 */
@Service
public class DeploymentLogPlans {

    /**
     * How long a plan is reused at most. Long enough for a full publication of a hundred parts to compute a plan
     * a few times rather than once per part.
     */
    static final Duration MAX_AGE = Duration.ofMinutes(10);

    private final DeploymentLogPages pages;
    private final DeploymentLogImportRepository imports;

    /** Guarded by this. */
    private Held held;

    public DeploymentLogPlans(DeploymentLogPages pages, DeploymentLogImportRepository imports) {
        this.pages = pages;
        this.imports = imports;
    }

    /**
     * The plan of the site for a build at the given time: the one held, if it is still current, and a new one as
     * of that time otherwise.
     */
    public synchronized DeploymentLogSitePlan plan(Instant now) {
        // Read before the plan: an import that ends while it is computed makes the next build compute another.
        List<Instant> importsEnded = whenTheImportsLastEnded();
        if (held != null && held.importsEnded().equals(importsEnded) && isYoungEnough(held.plan(), now)) {
            return held.plan();
        }
        DeploymentLogSitePlan plan = pages.plan(now);
        held = new Held(importsEnded, plan);
        return plan;
    }

    private List<Instant> whenTheImportsLastEnded() {
        return Arrays.stream(DeploymentLogImportRun.values())
                .map(run -> imports.state(run).lastAttemptAt())
                .toList();
    }

    /** A build at a time before the plan's - a clock set back - gets a plan of its own time. */
    private static boolean isYoungEnough(DeploymentLogSitePlan plan, Instant now) {
        return !now.isBefore(plan.generatedAt()) && !now.isAfter(plan.generatedAt().plus(MAX_AGE));
    }

    /** @param importsEnded when each run of the import had last ended as the plan was computed */
    private record Held(List<Instant> importsEnded, DeploymentLogSitePlan plan) {
    }
}
