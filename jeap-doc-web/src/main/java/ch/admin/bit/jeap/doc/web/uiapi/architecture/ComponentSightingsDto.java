package ch.admin.bit.jeap.doc.web.uiapi.architecture;

import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings.SystemSightings;

import java.util.List;

/**
 * When the components of one system were last seen, as the component pages read it. The display value is the
 * one the generated pages print, so that the wording stays in one place.
 */
record ComponentSightingsDto(String system, String environment, List<SightingDto> components) {

    record SightingDto(String name, String lastSeenAt, String lastSeen, boolean stale) {
    }

    static ComponentSightingsDto of(SystemSightings sightings) {
        return new ComponentSightingsDto(sightings.system(), sightings.environment(), sightings.components().stream()
                .map(sighting -> new SightingDto(sighting.component(),
                        sighting.lastSeenAt() == null ? null : sighting.lastSeenAt().toString(),
                        sighting.lastSeen(), sighting.stale()))
                .toList());
    }
}
