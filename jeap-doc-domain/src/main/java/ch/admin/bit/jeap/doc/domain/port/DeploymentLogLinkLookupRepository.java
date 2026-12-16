package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;

import java.util.Optional;

/**
 * The pages each published part of a deployment site has, as the details read API links to them: one lookup per
 * part, that of its newest publication, and a site's lookup is that of its parts together.
 * <p>
 * <b>A part's lookup goes with the record of the build that stored it.</b> A part that departs from its site or is
 * removed by an operator takes it along, and so does the clean-up of old build records.
 */
public interface DeploymentLogLinkLookupRepository {

    /**
     * Replaces the part's lookup with that of a build of it just published, unless the stored one was written by
     * a later build of the part.
     */
    void store(PartKey part, long buildId, DeploymentLogLinkLookup lookup);

    /** The site whose part was stored last, empty before any part of any site is published. */
    Optional<String> newestSite();

    /**
     * What tells the site's lookup as it is stored apart from any earlier state of it, without reading it: it
     * changes with every part stored or removed. Empty before a part of the site is published.
     */
    Optional<String> versionOf(String siteId);

    /** The lookups of every part of the site as one, empty before a part of the site is published. */
    Optional<DeploymentLogLinkLookup> of(String siteId);
}
