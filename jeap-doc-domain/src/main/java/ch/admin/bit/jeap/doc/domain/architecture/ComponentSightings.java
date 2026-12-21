package ch.admin.bit.jeap.doc.domain.architecture;

import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.port.DisplayReads;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * When the components of one system were last seen, for the component pages that show it live.
 * <p>
 * <b>Not written into the pages.</b> An importer of the architecture repository moves a component's last
 * sighting whenever it sees the component again. Written into a page, every import that stores the model again
 * would change every component page of the landscape, and every system would be generated again for a value
 * nobody documented. So the page carries a placeholder and the site template reads this.
 * <p>
 * Whether a component is stale is judged here, when the page is shown, and not when it was generated: a page
 * that is not generated again would otherwise never warn.
 */
@Service
@RequiredArgsConstructor
public class ComponentSightings {

    private final DisplayReads reads;
    private final DocumentationSites sites;
    private final Clock clock;

    /**
     * @param environment the environment tree the page is in
     * @param system      the system's name in the architecture model
     * @return empty where the environment has no such system, or no site documents the environment
     */
    public Optional<SystemSightings> ofSystem(String environment, String system) {
        if (environment == null || environment.isBlank() || system == null || system.isBlank()) {
            return Optional.empty();
        }
        if (!isDocumented(environment)) {
            // What no open site documents is not answered either.
            return Optional.empty();
        }
        List<ComponentSighting> sightings = reads.sightingsOf(environment, system);
        if (sightings.isEmpty()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return Optional.of(new SystemSightings(system, environment, sightings.stream()
                .map(sighting -> Sighting.of(sighting, now))
                .toList()));
    }

    private boolean isDocumented(String environment) {
        return sites.all().stream()
                .anyMatch(site -> site.environments().stream().anyMatch(each -> each.id().equals(environment)));
    }

    /**
     * The sightings of one system's components.
     *
     * @param system      the system as it was asked for
     * @param environment the environment the sightings are of
     * @param components  one entry per component, sorted by name
     */
    public record SystemSightings(String system, String environment, List<Sighting> components) {

        public SystemSightings {
            components = List.copyOf(components);
        }
    }

    /**
     * One component's last sighting.
     *
     * @param component  the component's name in the architecture model
     * @param lastSeenAt when it was last seen, or null where no importer reported it
     * @param lastSeen   that moment as a page prints it, or null
     * @param stale      whether nothing has seen it for {@link DocumentedComponent#STALE_AFTER}
     */
    public record Sighting(String component, Instant lastSeenAt, String lastSeen, boolean stale) {

        static Sighting of(ComponentSighting sighting, Instant now) {
            if (sighting.lastSeen() == null) {
                return new Sighting(sighting.component(), null, null, false);
            }
            Instant lastSeenAt = sighting.lastSeen().toInstant();
            return new Sighting(sighting.component(), lastSeenAt, DisplayTime.of(sighting.lastSeen()),
                    lastSeenAt.isBefore(now.minus(DocumentedComponent.STALE_AFTER)));
        }
    }
}
