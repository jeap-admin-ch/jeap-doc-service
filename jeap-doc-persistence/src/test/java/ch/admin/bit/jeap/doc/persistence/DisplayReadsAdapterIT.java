package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.port.DisplayReads;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static ch.admin.bit.jeap.doc.persistence.ReplicaRoutingRecorder.routingOf;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every display read runs in a transaction routed to the read replica, and a read of a write flow does not.
 * <p>
 * The replica is switched on but there is only one database, so what is checked is the routing decision each
 * connection is taken under - the one the replica's data source acts on. See {@link ReplicaRoutingRecorder}.
 */
class DisplayReadsAdapterIT extends PostgresTestContainerBase {

    private static final Map<Class<?>, Object> ARGUMENTS = Map.of(
            String.class, "display-reads",
            int.class, 5,
            long.class, 1L,
            PartKey.class, PartKey.shellOf("display-reads"),
            ArchitectureImportKind.class, ArchitectureImportKind.MODEL);

    @Autowired
    private DisplayReads reads;

    @Autowired
    private DocumentationBuildRepository builds;

    static List<Method> everyDisplayRead() {
        return Arrays.stream(DisplayReads.class.getMethods()).toList();
    }

    @ParameterizedTest
    @MethodSource("everyDisplayRead")
    void aDisplayRead_isRoutedToTheReplica(Method read) throws Exception {
        Object[] arguments = Arrays.stream(read.getParameterTypes()).map(ARGUMENTS::get).toArray();

        List<Boolean> routed = routingOf(() -> read.invoke(reads, arguments));

        assertThat(routed).describedAs(read.getName()).isNotEmpty().containsOnly(true);
    }

    @Test
    void aReadOfTheRepository_staysOnThePrimary() throws Exception {
        List<Boolean> routed = routingOf(() -> builds.publishedPartsOf("display-reads"));

        assertThat(routed).isNotEmpty().containsOnly(false);
    }
}
