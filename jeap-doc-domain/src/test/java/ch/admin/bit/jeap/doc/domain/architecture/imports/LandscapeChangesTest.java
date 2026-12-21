package ch.admin.bit.jeap.doc.domain.architecture.imports;

import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.ContractRole;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.MessageContract;
import ch.admin.bit.jeap.doc.domain.architecture.MessageKind;
import ch.admin.bit.jeap.doc.domain.architecture.RelationKind;
import ch.admin.bit.jeap.doc.domain.architecture.SystemRelation;
import org.junit.jupiter.api.Test;

import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LandscapeChangesTest {

    private static final ZonedDateTime MORNING = ZonedDateTime.parse("2026-08-28T06:00:00Z");

    @Test
    void between_whenOnlyWhenAComponentWasLastSeenMoved_thenNothingChanged() {
        ArchitectureModel before = ArchitectureModel.of(List.of(system("orders", "Orders", MORNING)));
        ArchitectureModel after = ArchitectureModel.of(List.of(system("orders", "Orders", MORNING.plusHours(5))));

        assertThat(LandscapeChanges.between(before, after).isEmpty()).isTrue();
    }

    /** The page of a system names the systems it calls, so a change to one is a change to the other. */
    @Test
    void between_whenASystemChanged_thenTheOtherEndOfItsRelationsIsAffectedToo() {
        DocumentedSystem shipping = system("shipping", "Ships", MORNING);
        DocumentedSystem catalog = system("catalog", "Lists", MORNING);
        ArchitectureModel before = ArchitectureModel.of(List.of(callingShipping(system("orders", "Orders", MORNING)),
                shipping, catalog));
        ArchitectureModel after = ArchitectureModel.of(List.of(callingShipping(system("orders", "Orders", MORNING)),
                system("shipping", "Ships parcels", MORNING), catalog));

        LandscapeChanges changes = LandscapeChanges.between(before, after);

        assertThat(changes.changed()).containsExactly("shipping");
        assertThat(changes.affected()).containsExactlyInAnyOrder("shipping", "orders");
    }

    /** The consumers of a message are named on its page, and the page of a consumer names the message. */
    @Test
    void between_whenAMessageChanged_thenTheSystemsOfItsContractsAreAffectedToo() {
        DocumentedSystem shipping = system("shipping", "Ships", MORNING);
        ArchitectureModel before = ArchitectureModel.of(List.of(
                withMessage(system("orders", "Orders", MORNING), "orders-topic"), shipping));
        ArchitectureModel after = ArchitectureModel.of(List.of(
                withMessage(system("orders", "Orders", MORNING), "orders-topic-v2"), shipping));

        LandscapeChanges changes = LandscapeChanges.between(before, after);

        assertThat(changes.changed()).containsExactly("orders");
        assertThat(changes.affected()).containsExactlyInAnyOrder("orders", "shipping");
    }

    @Test
    void between_whenASystemWasRemoved_thenItAndTheSystemsThatCalledItAreAffected() {
        ArchitectureModel before = ArchitectureModel.of(List.of(callingShipping(system("orders", "Orders", MORNING)),
                system("shipping", "Ships", MORNING)));
        ArchitectureModel after = ArchitectureModel.of(List.of(callingShipping(system("orders", "Orders", MORNING))));

        LandscapeChanges changes = LandscapeChanges.between(before, after);

        assertThat(changes.changed()).containsExactly("shipping");
        assertThat(changes.affected()).containsExactlyInAnyOrder("shipping", "orders");
    }

    private static DocumentedSystem system(String name, String description, ZonedDateTime lastSeen) {
        DocumentedComponent component = new DocumentedComponent(name + "-scs", name + "-scs", null,
                ComponentType.of("BACKEND"), null, null, lastSeen, List.of(), null, null, null);
        return new DocumentedSystem(name, name, description, List.of(), null, List.of(component), List.of(),
                List.of());
    }

    private static DocumentedSystem callingShipping(DocumentedSystem system) {
        return new DocumentedSystem(system.name(), system.slug(), system.description(), List.of(), null,
                system.components(), List.of(new SystemRelation(RelationKind.REST_API, system.name(),
                system.name() + "-scs", null, "shipping-scs", null, "GET", "/parcels", null)), List.of());
    }

    private static DocumentedSystem withMessage(DocumentedSystem system, String topic) {
        DocumentedMessage message = new DocumentedMessage("OrderPlacedEvent", "order-placed-event",
                MessageKind.EVENT, null, topic, null, null, null, List.of(), List.of(
                new MessageContract(ContractRole.CONSUMES, "shipping-scs", "shipping", topic, List.of("1.0.0"))));
        return new DocumentedSystem(system.name(), system.slug(), system.description(), List.of(), null,
                system.components(), List.of(), List.of(message));
    }
}
