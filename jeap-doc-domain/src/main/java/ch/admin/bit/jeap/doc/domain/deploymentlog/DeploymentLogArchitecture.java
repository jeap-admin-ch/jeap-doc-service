package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Where the deployment site links into the architecture documentation: only from the component page and the system
 * overview, and only where a component leads there.
 * <p>
 * <b>A component is matched by name, ignoring case</b>, in the model of the architecture site's main environment
 * first and otherwise in the first other environment whose model has a component of that name. Its owner is the one
 * architecture system that holds the name there. A name two systems hold has no owner: a link could lead to the
 * wrong one. The system of the deployment log is never matched by its name or aliases, since the two sources may
 * name the same system differently.
 * <p>
 * <b>The architecture site</b> is the default site where it documents the systems, and otherwise the first site in
 * configuration order that does. Without one there are no architecture links. Before any model was imported there
 * are none either, and the deployment site is published all the same.
 */
@Service
public class DeploymentLogArchitecture {

    private final ArchitectureModelSource models;
    private final Optional<Site> architectureSite;

    public DeploymentLogArchitecture(ArchitectureModelSource models, DocumentationSites sites) {
        this.models = models;
        this.architectureSite = architectureSiteOf(sites.all());
    }

    /** The site the architecture links lead into, empty where no site documents the systems. */
    public Optional<Site> architectureSite() {
        return architectureSite;
    }

    /**
     * The stored models of the architecture site's environments, the main environment first, as one moment for a
     * whole build.
     */
    public Models read() {
        if (architectureSite.isEmpty()) {
            return Models.NONE;
        }
        List<EnvironmentModel> read = new ArrayList<>();
        architectureSite.get().environments().stream()
                .sorted(Comparator.comparing((SiteEnvironment environment) -> !environment.main())
                        .thenComparingInt(SiteEnvironment::order))
                .forEach(environment -> read.add(new EnvironmentModel(environment,
                        models.read(environment.id()).model())));
        return new Models(read);
    }

    static Optional<Site> architectureSiteOf(List<Site> sites) {
        List<Site> documenting = sites.stream()
                .filter(site -> SystemDocumentationContent.SOURCE_ID.equals(site.content()))
                .toList();
        return documenting.stream().filter(site -> Site.DEFAULT_SITE.equals(site.id())).findFirst()
                .or(() -> documenting.stream().findFirst());
    }

    /** The model of one environment of the architecture site. */
    public record EnvironmentModel(SiteEnvironment environment, ArchitectureModel model) {
    }

    /** The architecture system that owns a component, and the component in it. */
    public record ComponentOwner(SiteEnvironment environment, DocumentedSystem system, DocumentedComponent component) {
    }

    /**
     * An architecture system that owns components a system overview lists.
     *
     * @param owned how many of them it owns
     */
    public record SystemOwner(SiteEnvironment environment, DocumentedSystem system, int owned) {

        SystemOwner withOwned(int count) {
            return new SystemOwner(environment, system, count);
        }
    }

    /** The models of a build. */
    public record Models(List<EnvironmentModel> environments) {

        /** No model: nothing is linked into the architecture documentation. */
        public static final Models NONE = new Models(List.of());

        public Models {
            environments = List.copyOf(environments);
        }

        /**
         * The owner of a component: in the first model that has a component of its name, the one system holding
         * it - empty where none or several do.
         */
        public Optional<ComponentOwner> ownerOf(String componentName) {
            if (componentName == null || componentName.isBlank()) {
                return Optional.empty();
            }
            for (EnvironmentModel environment : environments) {
                List<DocumentedSystem> holding = environment.model().systemsOf(componentName);
                if (holding.isEmpty()) {
                    continue;
                }
                if (holding.size() > 1) {
                    return Optional.empty();
                }
                DocumentedSystem system = holding.getFirst();
                return system.components().stream()
                        .filter(component -> component.name().equalsIgnoreCase(componentName))
                        .findFirst()
                        .map(component -> new ComponentOwner(environment.environment(), system, component));
            }
            return Optional.empty();
        }

        /**
         * Every architecture system owning at least one of the components, the one owning most first, then by name.
         * A system the main model knows is linked there; otherwise where its first component was found.
         */
        public List<SystemOwner> ownersOf(Collection<String> componentNames) {
            Map<String, ComponentOwner> firstFound = new LinkedHashMap<>();
            Map<String, Integer> owned = new LinkedHashMap<>();
            for (String componentName : componentNames.stream().distinct().toList()) {
                ownerOf(componentName).ifPresent(owner -> {
                    String key = owner.system().name().toLowerCase(Locale.ROOT);
                    firstFound.putIfAbsent(key, owner);
                    owned.merge(key, 1, Integer::sum);
                });
            }
            List<SystemOwner> owners = new ArrayList<>();
            firstFound.forEach((key, owner) -> owners.add(onMain(owner).orElseGet(() ->
                    new SystemOwner(owner.environment(), owner.system(), 0)).withOwned(owned.get(key))));
            owners.sort(Comparator.comparingInt(SystemOwner::owned).reversed()
                    .thenComparing(owner -> owner.system().name(), String.CASE_INSENSITIVE_ORDER));
            return owners;
        }

        private Optional<SystemOwner> onMain(ComponentOwner owner) {
            if (environments.isEmpty() || !environments.getFirst().environment().main()) {
                return Optional.empty();
            }
            EnvironmentModel main = environments.getFirst();
            return main.model().systems().stream()
                    .filter(system -> system.name().equalsIgnoreCase(owner.system().name()))
                    .findFirst()
                    .map(system -> new SystemOwner(main.environment(), system, 0));
        }
    }
}
