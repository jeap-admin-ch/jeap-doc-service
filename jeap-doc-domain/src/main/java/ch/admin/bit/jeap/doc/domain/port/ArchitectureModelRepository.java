package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentSighting;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;

import java.time.Instant;
import java.util.List;

/**
 * Where the imported architecture model of an environment is kept.
 * <p>
 * There is no method for changing part of a landscape. An import fetches the whole thing and replaces the
 * whole thing, so a build always reads one consistent moment and nothing has to detect that a system was
 * deleted upstream.
 */
public interface ArchitectureModelRepository {

    /**
     * The whole landscape of one environment, assembled from the tables, and when it was imported.
     * {@link ArchitectureSnapshot#empty()} when the environment has never been imported.
     * <p>
     * A generation run calls this once per environment, so it has to cost a fixed number of queries and not
     * one per system.
     * <p>
     * <b>Out of one snapshot of the database.</b> The tables are read one after another, each keyed by the
     * identifiers the query before it returned, while an import may be replacing all of them - so an
     * implementation that lets a statement see a moment its predecessor did not returns systems with no
     * components at all. See {@link ArchitectureSnapshot}.
     */
    ArchitectureSnapshot read(String environment);

    /**
     * The slugs of the systems stored for one environment, sorted.
     * <p>
     * What the parts of a site are made of - see {@link ch.admin.bit.jeap.doc.domain.SitePartition}. It is a
     * projection and not a landscape: a part per system is asked for far more often than a model is read.
     */
    List<String> systemSlugsOf(String environment);

    /**
     * When each component of one system was last seen, sorted by component name. Empty for a system the
     * environment does not have.
     * <p>
     * A projection for the pages that show it live: the value moves whenever the architecture repository sees a
     * component again, so it is not written into a page - see {@code ComponentSightings}.
     *
     * @param system the system's name in the architecture model, matched ignoring case
     */
    List<ComponentSighting> sightingsOf(String environment, String system);

    /**
     * Replaces everything stored for one environment with the given landscape, in one transaction.
     *
     * @param importedAt when the landscape was read from the architecture repository, which every generated
     *                   page names
     */
    void replace(String environment, ArchitectureModel model, Instant importedAt);
}
