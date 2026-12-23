package ch.admin.bit.jeap.doc.domain;

import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.BuildMetrics;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportScope;
import ch.admin.bit.jeap.doc.domain.content.ContentSource;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportScope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Asks for a part of a documentation site to be published.
 * <p>
 * Everything that wants documentation rebuilt comes through here - an upload, the architecture import, an
 * operator - so there is exactly one path to a build and the collapsing rule covers all of them: a request
 * that is already pending is left alone, and however many triggers arrive while a build runs, the next run
 * serves all of them at once.
 * <p>
 * <b>A trigger also asks this instance to look now</b>, rather than at its next poll - see
 * {@link DocumentationBuildPickup}. It is advisory: the request is what a build rests on.
 * <p>
 * <b>What may not be skipped is decided here.</b> An operator's ask carries {@code forced}, so the build it
 * leads to is run whether the content moved or not; an upload and an import do not, because their whole
 * subject is content that moved and the digest is right about them. It is a field of the request rather than
 * a reading of the trigger, since a request already pending keeps the trigger that asked first.
 * <p>
 * <b>A trigger that asks for every part of a site mints a {@link Publication}</b> and puts its identifier on
 * every one of those requests, so that the wall clock of a full publication is a thing the service can measure
 * across its instances. An upload does not: one part is not a publication.
 * <p>
 * <b>Only the upload and the scoped deployment-log import name what changed.</b> An upload names one system, and
 * the webhook calls behind a scoped import name systems and Jira projects. Every other import asks for the whole
 * site: which systems its landscape changed is a question this variant does not ask, because a part is a system
 * and a system is quick to generate - so asking is more machinery than rebuilding.
 * <p>
 * <b>What a trigger names is a thing, not a part.</b> An upload names a system, the import names a system in an
 * environment; which part carries it is the {@link SitePartition}'s answer, and that is the whole reason this
 * class talks to one.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentationBuildTrigger {

    private final DocumentationBuildRequestRepository requests;
    private final DocumentationSites sites;
    private final SitePartition partition;
    private final ArchitectureModelSource architectureModel;
    /** Which sites an import asks for at all: those whose content comes from the architecture model. */
    private final ContentSources contentSources;
    private final BuildMetrics metrics;
    /** Which parts of a site have been published, for a scoped import during a site's first publication. */
    private final DocumentationBuildRepository builds;
    private final DocumentationBuildPickup pickup;
    private final Clock clock;

    /**
     * Asks for the documentation of one system to be published, because something was uploaded for it - unless
     * that site does not want to be published on upload.
     * <p>
     * <b>An upload names no environment</b> ({@code DocumentationUploadDescriptor} carries the site, the system,
     * the component and the version), so the partition decides which parts that touches. With a part per system
     * it is exactly one.
     * <p>
     * <b>The shell is asked for too.</b> It holds the systems index, which changes when a system gets its first
     * documentation or loses its last. A shell whose content did not move is not generated.
     * <p>
     * <b>A system the site no longer has is not asked for.</b> After its last set is removed, a system nothing
     * else knows has no content, and its build would fail. Its published pages are taken away by
     * {@link DepartedParts}, like those of a system that left the landscape.
     */
    public void requestBecauseOfUpload(String site, String system) {
        sites.find(site)
                .filter(Site::publishOnUpload)
                .ifPresent(configured -> {
                    List<SitePart> parts = shellAndPartsStillOnTheSite(configured,
                            partition.partsDocumenting(configured, null, system));
                    // No publication: an upload asks for one system, and that is not a publication. Not
                    // forced either - an upload changes the content, so the digest decides and is right.
                    requestParts(parts, BuildTrigger.UPLOAD, null, false);
                    metrics.triggered(configured.id(), BuildTrigger.UPLOAD, parts.size());
                });
    }

    /**
     * Asks for the documentation of one environment's landscape to be published, and reports how many parts
     * that was.
     * <p>
     * <b>Every part of it</b>: what an operator's import and the catch-up at startup ask for. A scheduled round
     * asks for what moved instead - see the variant taking the scopes. A part whose pages hash to what is
     * published is not generated, so the price of not knowing which systems moved is the content of every part.
     * <p>
     * Every site that has this environment and whose content comes from the architecture model, because an
     * environment is not a site's own: one landscape can be documented by several of them.
     */
    public int requestBecauseTheArchitectureWasImported(String environment) {
        int requested = 0;
        for (Site site : sites.all()) {
            if (!contentSources.of(site).publishedByTheArchitectureImport()
                || site.environments().stream().noneMatch(each -> each.id().equals(environment))) {
                continue;
            }
            List<SitePart> parts = partition.partsOf(site);
            requestParts(parts, BuildTrigger.IMPORT, Publication.askedAt(clock.instant()), false);
            metrics.triggered(site.id(), BuildTrigger.IMPORT, parts.size());
            requested += parts.size();
        }
        return requested;
    }

    /**
     * Asks for the documentation a scheduled round of the architecture import changed, and reports how many
     * parts that was.
     * <p>
     * Per site, what its environments changed together, so that a round over four environments asks for a
     * part once. An environment that changed everything asks for every part, as a publication. Otherwise the
     * shell and the parts of the named systems the site still has; that is no publication, the way an upload
     * is none.
     *
     * @param changed what the round changed, by environment
     */
    public int requestBecauseTheArchitectureWasImported(Map<String, ImportScope> changed) {
        int requested = 0;
        for (Site site : sites.all()) {
            if (!contentSources.of(site).publishedByTheArchitectureImport()) {
                continue;
            }
            List<SitePart> parts = partsChangedOn(site, changed);
            if (parts != null && parts.isEmpty()) {
                continue;
            }
            if (parts == null) {
                parts = partition.partsOf(site);
                requestParts(parts, BuildTrigger.IMPORT, Publication.askedAt(clock.instant()), false);
            } else {
                requestParts(parts, BuildTrigger.IMPORT, null, false);
            }
            metrics.triggered(site.id(), BuildTrigger.IMPORT, parts.size());
            requested += parts.size();
        }
        return requested;
    }

    /**
     * The parts of one site that the changed environments name, or null for every part.
     */
    private List<SitePart> partsChangedOn(Site site, Map<String, ImportScope> changed) {
        Map<PartKey, SitePart> documenting = new LinkedHashMap<>();
        for (SiteEnvironment environment : site.environments()) {
            ImportScope scope = changed.get(environment.id());
            if (scope == null || scope.isEmpty()) {
                continue;
            }
            if (scope.wholeEnvironment()) {
                return null;
            }
            for (String system : scope.systems()) {
                partition.partsDocumenting(site, environment.id(), system)
                        .forEach(part -> documenting.putIfAbsent(part.key(), part));
            }
        }
        if (documenting.isEmpty()) {
            return List.of();
        }
        return shellAndPartsStillOnTheSite(site, List.copyOf(documenting.values()));
    }

    /**
     * Asks for every part of every site that no import publishes, and reports how many parts that was.
     * <p>
     * A site whose environments have no architecture repository behind them is asked for by no import, so its only
     * other triggers are an upload and an operator. The content digest covers the site template and what the generator
     * writes, so such a site would keep serving what an earlier release generated - a template change would reach it
     * only when somebody uploaded something. Nearly free all the same: a part whose content has not moved is not
     * generated.
     * <p>
     * Sites an import does publish are left alone here, so that a landscape is not asked for twice.
     */
    public int requestBecauseNothingElsePublishesTheSite() {
        int requested = 0;
        for (Site site : sites.all()) {
            if (isPublishedByAnImport(site)) {
                continue;
            }
            List<SitePart> parts = partition.partsOf(site);
            requestParts(parts, BuildTrigger.SCHEDULE, Publication.askedAt(clock.instant()), false);
            metrics.triggered(site.id(), BuildTrigger.SCHEDULE, parts.size());
            requested += parts.size();
        }
        return requested;
    }

    private boolean isPublishedByAnImport(Site site) {
        ContentSource source = contentSources.of(site);
        // The governance import is instance-wide, so a governance site has no environment to check it
        // against - unlike the architecture import, which only excludes an environment the model is actually
        // configured for.
        if (source.publishedByTheGovernanceImport() || source.publishedByTheDeploymentLogImport()) {
            return true;
        }
        return source.publishedByTheArchitectureImport() && site.environments().stream()
                .anyMatch(environment -> architectureModel.isConfiguredFor(environment.id()));
    }

    /**
     * Asks for every part of every site whose content is published by the governance import, and reports how
     * many parts that was.
     * <p>
     * Unlike {@link #requestBecauseTheArchitectureWasImported}, there is no environment to ask for: the
     * Governance Service is read once per instance, so this asks for every such site at once.
     */
    public int requestBecauseTheGovernanceWasImported() {
        int requested = 0;
        for (Site site : sites.all()) {
            if (!contentSources.of(site).publishedByTheGovernanceImport()) {
                continue;
            }
            List<SitePart> parts = partition.partsOf(site);
            requestParts(parts, BuildTrigger.IMPORT, Publication.askedAt(clock.instant()), false);
            metrics.triggered(site.id(), BuildTrigger.IMPORT, parts.size());
            requested += parts.size();
        }
        return requested;
    }

    /**
     * Asks for the parts that a scoped deployment-log import changed, of every site whose content the deployment-log
     * import publishes, and reports how many parts that was: the import of what webhook calls named, so the content
     * source names the parts of that - the shell, and the parts of the systems and Jira projects of the scope.
     * <p>
     * No publication: a few parts are not one. The request carries when the first webhook call behind the import was
     * received, and a request already pending keeps the earlier of the two, so that the webhook-to-publication
     * metric starts at the first call the build serves.
     * <p>
     * No other import asks for such a site - sites do not trigger each other - so a change of the architecture
     * model reaches its links with the next hourly import.
     * <p>
     * <b>The parts that have never been published are asked for as well</b>, without the call. The shell must not
     * be published before them, or nothing serves their pages - and only a pending request holds the shell back
     * (see {@link BuildPickUpOrder}). That is the first publication after an upgrade from a whole-site one, where
     * the old shell answers for every part until the new one replaces it: without this, a webhook call before the
     * hourly import would publish the new shell over it with only the parts of its scope. Once every part has
     * been published, this asks for nothing more.
     */
    public int requestBecauseTheDeploymentLogWasImported(DeploymentLogImportScope scope) {
        int requested = 0;
        for (Site site : sites.all()) {
            ContentSource source = contentSources.of(site);
            if (!source.publishedByTheDeploymentLogImport()) {
                continue;
            }
            List<SitePart> parts = source.partsChangedBy(site, scope);
            requestParts(parts, BuildTrigger.IMPORT, null, false, scope.notifiedAt());
            List<SitePart> neverPublished = neverPublishedPartsOf(site, parts);
            requestParts(neverPublished, BuildTrigger.IMPORT, null, false);
            metrics.triggered(site.id(), BuildTrigger.IMPORT, parts.size() + neverPublished.size());
            requested += parts.size() + neverPublished.size();
        }
        return requested;
    }

    /** The parts of the site that have never been published and are not among those already asked for. */
    private List<SitePart> neverPublishedPartsOf(Site site, List<SitePart> askedFor) {
        Set<String> published = builds.publishedPartsOf(site.id()).stream()
                .map(PublishedPart::part)
                .collect(Collectors.toSet());
        Set<PartKey> asked = askedFor.stream().map(SitePart::key).collect(Collectors.toSet());
        return partition.partsOf(site).stream()
                .filter(part -> !published.contains(part.key().part()) && !asked.contains(part.key()))
                .toList();
    }

    /**
     * Asks for every part of every site whose content the deployment-log import publishes, after an hourly or a
     * full import, and reports how many parts that was. Like the governance import, there is no environment: one
     * Deployment Log Service feeds the instance.
     * <p>
     * Every part, whatever the import found: the lists of a part are counted back in whole days from today, so they
     * move at midnight without a change of the data. A part whose content did not move is not generated.
     */
    public int requestBecauseTheDeploymentLogWasReconciled() {
        int requested = 0;
        for (Site site : sites.all()) {
            if (!contentSources.of(site).publishedByTheDeploymentLogImport()) {
                continue;
            }
            List<SitePart> parts = partition.partsOf(site);
            requestParts(parts, BuildTrigger.IMPORT, Publication.askedAt(clock.instant()), false);
            metrics.triggered(site.id(), BuildTrigger.IMPORT, parts.size());
            requested += parts.size();
        }
        return requested;
    }

    /**
     * Asks for one part to be published because somebody asked for it over the administration API, and reports
     * what became of the request.
     * <p>
     * Unlike {@link #requestBecauseOfUpload} this does <b>not</b> ask whether the site wants to be published on
     * upload: a site that is published only when something is uploaded to it is exactly the site somebody has to
     * be able to publish by hand. Whether the site and the part exist at all is decided by the caller, so that
     * an unknown one is refused rather than silently dropped.
     */
    public BuildRequestOutcome requestBecauseAnOperatorAsked(PartKey part) {
        boolean created = request(part, BuildTrigger.MANUAL, null, true);
        pickup.whenAskedFor();
        return new BuildRequestOutcome(created, standingRequestFor(part));
    }

    /**
     * Asks for <b>every</b> part of a site to be published, whether its content has moved or not.
     * <p>
     * What an operator gets when they force a publication: the digest is not consulted, because the reason to
     * force one is that something outside the content changed - the site template while it is being worked on,
     * most of all. Answers the parts that were asked for.
     */
    public List<SitePart> requestEveryPart(String site) {
        return sites.find(site)
                .map(configured -> {
                    List<SitePart> all = partition.partsOf(configured);
                    requestParts(all, BuildTrigger.MANUAL, Publication.askedAt(clock.instant()), true);
                    metrics.triggered(configured.id(), BuildTrigger.MANUAL, all.size());
                    return all;
                })
                .orElseGet(List::of);
    }

    /**
     * The request as it stands after the ask - the one just created, or the earlier one this ask joined.
     * <p>
     * It can be gone by the time it is read: the runner polls, and a request claimed in between is a build that
     * has already started. That is not worth a lock over, so the outcome says the request is no longer pending
     * and means it.
     */
    private BuildRequest standingRequestFor(PartKey part) {
        return requests.pending().stream()
                .filter(request -> request.part().equals(part))
                .findFirst()
                .orElse(null);
    }

    /**
     * The shell, and the parts of the system the site still has. Nothing when no part documents the system at
     * all, which is a name with no slug.
     */
    private List<SitePart> shellAndPartsStillOnTheSite(Site site, List<SitePart> documenting) {
        if (documenting.isEmpty()) {
            return documenting;
        }
        Set<PartKey> onTheSite = partition.partsOf(site).stream().map(SitePart::key).collect(Collectors.toSet());
        List<SitePart> parts = new ArrayList<>();
        parts.add(partition.shellOf(site));
        for (SitePart part : documenting) {
            if (part.isShell()) {
                // Asked for above already: a site that is its shell alone documents everything in it.
                continue;
            }
            if (onTheSite.contains(part.key())) {
                parts.add(part);
            } else {
                log.info("The site {} no longer has {}, so only its landing pages are asked for.", site.id(),
                        part.key());
            }
        }
        return parts;
    }

    /**
     * One wake-up for the lot, and after the requests are written: an import asks for fifty parts, and fifty
     * wake-ups would be forty-nine passes that find what the first one is already building.
     * <p>
     * <b>One transaction for the lot too.</b> The parts of a publication have to become owed together, or an
     * instance that sees the first of them and none of the rest builds it, finds nothing else owed, and
     * reports a publication that took seconds - see {@code DocumentationBuildRequestRepository.requestAll}.
     */
    private void requestParts(List<SitePart> parts, BuildTrigger trigger, Publication publication,
                              boolean forced) {
        requestParts(parts, trigger, publication, forced, null);
    }

    /** @param notifiedAt when the first webhook call behind the ask was received, null for any other ask */
    private void requestParts(List<SitePart> parts, BuildTrigger trigger, Publication publication,
                              boolean forced, Instant notifiedAt) {
        if (parts.isEmpty()) {
            return;
        }
        List<PartKey> keys = parts.stream().map(SitePart::key).toList();
        int created = notifiedAt == null
                ? requests.requestAll(keys, trigger, clock.instant(), publication, forced)
                : requests.requestAll(keys, trigger, clock.instant(), publication, forced, notifiedAt);
        log.info("A build of {} part(s) of {} was asked for by {}; {} of them were already pending.",
                parts.size(), parts.getFirst().site(), trigger, parts.size() - created);
        pickup.whenAskedFor();
    }

    private boolean request(PartKey part, BuildTrigger trigger, Publication publication, boolean forced) {
        if (requests.request(part, trigger, clock.instant(), publication, forced)) {
            log.info("A build of {} was asked for by {}.", part, trigger);
            return true;
        }
        log.debug("A build of {} is already pending; the {} trigger joins it{}.", part, trigger,
                forced ? " and it may no longer be skipped" : "");
        return false;
    }
}
