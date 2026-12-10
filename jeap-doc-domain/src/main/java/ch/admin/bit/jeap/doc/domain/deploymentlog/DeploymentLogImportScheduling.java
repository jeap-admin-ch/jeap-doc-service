package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogImportProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * Puts the hourly and the full deployment-log import on the schedules the configuration asks for, and says so in
 * the log.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
class DeploymentLogImportScheduling implements SchedulingConfigurer {

    private final DeploymentLogImportPickup pickup;
    private final DeploymentLogImportProperties properties;
    private final DeploymentLogUpstream upstream;
    private final DocumentationSites sites;
    private final ContentSources sources;

    @PostConstruct
    void checkSites() {
        if (upstream.isConfigured()) {
            return;
        }
        for (Site site : sites.all()) {
            if (sources.of(site).publishedByTheDeploymentLogImport()) {
                throw new IllegalStateException(("The site '%s' has content '%s' that requires a Deployment Log "
                        + "Service. Configure jeap.doc.deploymentlog.url and jeap.doc.deploymentlog.client-registration.")
                        .formatted(site.id(), site.content()));
            }
        }
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        if (!upstream.isConfigured()) {
            // The adapter says so at startup; an instance without a Deployment Log Service schedules nothing.
            return;
        }
        // Handed to the pickup, never run here: the scheduler's thread is shared with every other job.
        schedule(registrar, "jeap.doc.deploymentlog.import.cron", properties.getCron(), pickup::pollHourly,
                "hourly");
        schedule(registrar, "jeap.doc.deploymentlog.import.full-cron", properties.getFullCron(), pickup::pollFull,
                "full");
    }

    private static void schedule(ScheduledTaskRegistrar registrar, String property, String cron, Runnable task,
                                 String run) {
        if (cron == null || cron.isBlank() || Scheduled.CRON_DISABLED.equals(cron)) {
            log.info("The {} deployment-log import does not run on a schedule: '{}' is '{}'.", run, property, cron);
            return;
        }
        registrar.addCronTask(task, cron);
        log.info("The {} deployment-log import runs on the schedule '{}'.", run, cron);
    }
}
