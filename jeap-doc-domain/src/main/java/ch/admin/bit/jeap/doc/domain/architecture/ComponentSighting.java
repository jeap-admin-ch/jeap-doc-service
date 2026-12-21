package ch.admin.bit.jeap.doc.domain.architecture;

import java.time.ZonedDateTime;

/**
 * When an importer of the architecture repository last saw one component, as the import stored it.
 *
 * @param component the component's name in the architecture model
 * @param lastSeen  when it was last seen, or null where no importer reported it
 */
public record ComponentSighting(String component, ZonedDateTime lastSeen) {
}
