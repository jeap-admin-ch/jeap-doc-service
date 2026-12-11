package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;

import java.time.Instant;
import java.util.Optional;

/**
 * The pages each published deployment site has, as the details read API links to them: one lookup per site, that
 * of its newest publication.
 */
public interface DeploymentLogLinkLookupRepository {

    /**
     * Replaces the site's lookup with that of a publication, unless the stored one was written by a later build:
     * builds of one site may finish in another order than they started.
     */
    void store(String siteId, DeploymentLogLinkLookup lookup);

    /** When the build wrote the newest lookup of any site, without reading the lookup. */
    Optional<Instant> newestGeneratedAt();

    /** The newest lookup of any site. */
    Optional<DeploymentLogLinkLookup> newest();

    /** When the build wrote the site's lookup, without reading the lookup; empty before the site is published. */
    Optional<Instant> generatedAtOf(String siteId);

    /** The site's lookup, empty before the site is published. */
    Optional<DeploymentLogLinkLookup> of(String siteId);
}
