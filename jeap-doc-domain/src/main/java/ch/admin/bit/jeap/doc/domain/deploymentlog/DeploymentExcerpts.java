package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogExcerptProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository.ComponentOfSystem;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * The deployment excerpt of the components of one architecture page, for the pages that read it live.
 * <p>
 * <b>Answered from what the deployment-log import stored, and never from the Deployment Log Service</b>: the pages
 * ask on every view, and must not depend on another service being up. A deployment changes what this answers the
 * moment the import has stored it, without a page being rebuilt - which is why the excerpt is read rather than
 * written into the pages.
 * <p>
 * <b>Only where a site publishes the deployment log.</b> What is read here is open, and must not show what no open
 * site shows. The links lead into that site, to the pages its newest publication wrote
 * ({@link DeploymentLogLinkLookups#ofSite}), so a link leads to a page the site has.
 * <p>
 * <b>Matched by the component's name</b>, exactly first and ignoring case after that. The architecture model and
 * the deployment data may file a component under systems of different names, so the system is never matched.
 */
@Slf4j
@Service
public class DeploymentExcerpts {

    /** How many components one excerpt may ask for. The largest systems have a few dozen. */
    public static final int MAX_COMPONENTS = 100;

    /** How many of a component's latest deployments an excerpt carries. */
    public static final int LAST_DEPLOYMENTS = 5;

    private static final Comparator<DeploymentLogEntry> NEWEST_FIRST = Comparator
            .comparing(DeploymentLogEntry::startedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(DeploymentLogEntry::externalId, Comparator.nullsLast(Comparator.reverseOrder()));

    private final DeploymentLogResourceRepository resources;
    private final DeploymentLogDeploymentRepository deployments;
    private final DeploymentLogResourceContent content;
    private final DeploymentLogLinkLookups links;
    private final Clock clock;

    /** The site the links lead into. An excerpt without one would show what no site shows, so none is answered. */
    private final Optional<Site> deploymentSite;

    public DeploymentExcerpts(DeploymentLogResourceRepository resources, DeploymentLogDeploymentRepository deployments,
                              DeploymentLogResourceContent content, DeploymentLogLinkLookups links,
                              DocumentationSites sites, ContentSources contentSources,
                              DeploymentLogExcerptProperties properties, Clock clock) {
        this.resources = resources;
        this.deployments = deployments;
        this.content = content;
        this.links = links;
        this.clock = clock;
        this.deploymentSite = deploymentSite(sites, contentSources, properties.getSite());
    }

    /**
     * @param componentNames the components' names as the architecture model has them; blank names are ignored
     * @return empty where no site publishes the deployment log, nothing is stored yet, or the deployment data
     *         knows none of the components
     * @throws IllegalArgumentException for more than {@link #MAX_COMPONENTS} names
     */
    public Optional<DeploymentExcerpt> ofComponents(Collection<String> componentNames) {
        List<String> requested = componentNames == null ? List.of() : componentNames.stream()
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .toList();
        if (requested.size() > MAX_COMPONENTS) {
            throw new IllegalArgumentException("At most %d components, not %d."
                    .formatted(MAX_COMPONENTS, requested.size()));
        }
        if (requested.isEmpty() || deploymentSite.isEmpty()) {
            return Optional.empty();
        }
        return read(deploymentSite.get(), requested);
    }

    /**
     * The one site that publishes the deployment log, or the one that is named. Which of several the links lead
     * into is not for this service to guess, so that fails the startup.
     */
    private static Optional<Site> deploymentSite(DocumentationSites sites, ContentSources contentSources,
                                                 String named) {
        List<Site> publishing = sites.all().stream()
                .filter(site -> contentSources.of(site).publishedByTheDeploymentLogImport())
                .toList();
        List<String> ids = publishing.stream().map(Site::id).toList();
        if (named != null && !named.isBlank()) {
            return Optional.of(publishing.stream().filter(site -> site.id().equals(named)).findFirst()
                    .orElseThrow(() -> new IllegalStateException(("jeap.doc.deploymentlog.excerpts.site is '%s', "
                            + "which is not a site that shows the deployment log. Those are: %s.")
                            .formatted(named, ids))));
        }
        if (publishing.size() > 1) {
            throw new IllegalStateException(("The sites %s all show the deployment log. Set "
                    + "jeap.doc.deploymentlog.excerpts.site to the one the deployment excerpts link into.")
                    .formatted(ids));
        }
        return publishing.stream().findFirst();
    }

    private Optional<DeploymentExcerpt> read(Site site, List<String> requested) {
        DeploymentLogSystems index = stored(DeploymentLogResourceKind.SYSTEMS_INDEX, null,
                content::systems).orElseGet(DeploymentLogSystems::none);
        Map<String, Known> known = new LinkedHashMap<>();
        for (String name : requested) {
            matching(index, name).ifPresent(match -> known.putIfAbsent(DeploymentLogSlugs.keyOf(match.name()), match));
        }
        if (known.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Optional<DeploymentLogCurrentState>> states = new HashMap<>();
        Map<String, DeploymentLogCurrentState.Component> currentOf = new HashMap<>();
        for (Map.Entry<String, Known> entry : known.entrySet()) {
            String system = entry.getValue().system();
            Optional<DeploymentLogCurrentState> state = states.computeIfAbsent(DeploymentLogSlugs.keyOf(system),
                    key -> stored(DeploymentLogResourceKind.CURRENT_STATE, system, content::currentState));
            state.flatMap(current -> current.components().stream()
                            .filter(component -> component.name() != null)
                            .filter(component -> DeploymentLogSlugs.keyOf(component.name()).equals(entry.getKey()))
                            .findFirst())
                    .ifPresent(component -> currentOf.put(entry.getKey(), component));
        }

        Map<String, DeploymentLogEntry> currentDeployments = entriesById(deployments.findAll(currentOf.values().stream()
                .flatMap(component -> component.environments().stream())
                .map(DeploymentLogCurrentState.Cell::externalId)
                .filter(Objects::nonNull)
                .toList()));
        Map<String, List<DeploymentLogEntry>> latest = new HashMap<>();
        // Of the component of the system it was matched in: another system may have one of the same name.
        for (DeploymentLogEntry entry : entriesById(deployments.latestOfComponents(known.values().stream()
                .map(component -> new ComponentOfSystem(component.system(), component.name()))
                .toList(), LAST_DEPLOYMENTS)).values()) {
            if (entry.component() != null) {
                latest.computeIfAbsent(DeploymentLogSlugs.keyOf(entry.component()), key -> new ArrayList<>())
                        .add(entry);
            }
        }

        Links linksOfSite = linksOf(site);
        List<DeploymentExcerpt.Component> components = new ArrayList<>();
        for (Map.Entry<String, Known> entry : known.entrySet()) {
            Known component = entry.getValue();
            List<DeploymentExcerpt.Current> current = currentOf.containsKey(entry.getKey())
                    ? currentOf.get(entry.getKey()).environments().stream()
                    .filter(cell -> cell.version() != null)
                    .map(cell -> new DeploymentExcerpt.Current(cell.environment(), cell.version(),
                            inOwnZone(cell.deployedAt()), stateOf(currentDeployments.get(cell.externalId())),
                            // The current state may name a deployment not stored here, whose details are none.
                            currentDeployments.containsKey(cell.externalId())
                                    ? linksOfSite.details(cell.externalId()) : null))
                    .toList()
                    : List.of();
            List<DeploymentExcerpt.Deployment> lastDeployments = latest.getOrDefault(entry.getKey(), List.of())
                    .stream()
                    .sorted(NEWEST_FIRST)
                    .limit(LAST_DEPLOYMENTS)
                    .map(deployment -> new DeploymentExcerpt.Deployment(deployment.environment(),
                            deployment.version(), inOwnZone(deployment.startedAt()), deployment.state(),
                            deployment.undeployment(), linksOfSite.details(deployment.externalId())))
                    .toList();
            // A component the index lists that never ran anywhere has nothing to show.
            if (current.isEmpty() && lastDeployments.isEmpty()) {
                continue;
            }
            DeploymentLogLinks componentLinks = linksOfSite.of(component.system(), component.name());
            components.add(new DeploymentExcerpt.Component(component.name(),
                    new DeploymentExcerpt.SystemLink(component.system(), componentLinks.system()),
                    componentLinks.component(), current, lastDeployments));
        }
        if (components.isEmpty()) {
            return Optional.empty();
        }
        components.sort(Comparator.comparing(component -> DeploymentLogSlugs.keyOf(component.name())));
        return Optional.of(new DeploymentExcerpt(components));
    }

    /**
     * The component of this name the index lists, exactly first and ignoring case after that - the first system
     * listing it, in the index's order, where two do.
     */
    private static Optional<Known> matching(DeploymentLogSystems index, String name) {
        Known folded = null;
        for (DeploymentLogSystems.SystemEntry system : index.systems()) {
            if (system.name() == null) {
                continue;
            }
            for (DeploymentLogSystems.ComponentEntry component : system.components()) {
                if (component.name() == null) {
                    continue;
                }
                if (component.name().equals(name)) {
                    return Optional.of(new Known(component.name(), system.name()));
                }
                if (folded == null && component.name().equalsIgnoreCase(name)) {
                    folded = new Known(component.name(), system.name());
                }
            }
        }
        return Optional.ofNullable(folded);
    }

    private Map<String, DeploymentLogEntry> entriesById(List<DeploymentLogDeployment> stored) {
        Map<String, DeploymentLogEntry> entries = new LinkedHashMap<>();
        for (DeploymentLogDeployment deployment : stored) {
            content.entry(deployment.content()).ifPresent(entry -> entries.putIfAbsent(deployment.externalId(), entry));
        }
        return entries;
    }

    private static String stateOf(DeploymentLogEntry deployment) {
        return deployment == null ? null : deployment.state();
    }

    /**
     * The links of this site's newest publication - not another site's, whose pages may differ. Before the site
     * is first published, or where they cannot be read, there is none: the site has no page to lead to yet, not
     * even the details page.
     */
    private Links linksOf(Site site) {
        try {
            return links.ofSite(site.id()).map(lookup -> new Links(site.routePrefix(), lookup)).orElse(Links.NONE);
        } catch (RuntimeException e) {
            log.warn("The links of the deployment excerpt could not be read; it is answered without them: {}",
                    e.getMessage());
            return Links.NONE;
        }
    }

    /** In the offset of this service's time zone, as every time the generated pages print. */
    private OffsetDateTime inOwnZone(Instant time) {
        return time == null ? null : time.atZone(clock.getZone()).toOffsetDateTime();
    }

    private <T> Optional<T> stored(DeploymentLogResourceKind kind, String key, Function<byte[], Optional<T>> parser) {
        return resources.find(kind, key).flatMap(resource -> parser.apply(resource.content()));
    }

    /** A component the index lists, under the names the deployment data has. */
    private record Known(String name, String system) {
    }

    /** Paths below the context path, into the site: its route prefix and the page's path on it. */
    private record Links(String routePrefix, DeploymentLogLinkLookup lookup) {

        static final Links NONE = new Links(null, null);

        DeploymentLogLinks of(String system, String component) {
            if (lookup == null) {
                return DeploymentLogLinks.NONE;
            }
            DeploymentLogLinks found = lookup.linksOf(system, component, List.of());
            return new DeploymentLogLinks(prefixed(found.system()), prefixed(found.component()), Map.of());
        }

        String details(String externalId) {
            return lookup == null || externalId == null ? null : prefixed(DeploymentLogPaths.details(externalId));
        }

        private String prefixed(String path) {
            return path == null ? null : routePrefix + path;
        }
    }
}
