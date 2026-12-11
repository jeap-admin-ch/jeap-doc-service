package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the details read API links to: the pages of the deployment site as its newest publication wrote them.
 * <p>
 * <b>Stored by the build, read by the API.</b> A build stores the lookup of the plan it wrote the site by once
 * the site is published, so the links lead to the pages the published site has. The API computes no plan.
 * <p>
 * <b>Held until a newer one is published.</b> A request reads when the newest lookup was written, which is one
 * row, and reads the lookup itself only when that changed - also when another instance published it.
 */
@Service
@RequiredArgsConstructor
public class DeploymentLogLinkLookups {

    private final DeploymentLogLinkLookupRepository lookups;

    private volatile DeploymentLogLinkLookup held;

    private final Map<String, DeploymentLogLinkLookup> heldBySite = new ConcurrentHashMap<>();

    /** Stores the lookup of a publication of the site, after the site is published. */
    public void published(String siteId, DeploymentLogLinkLookup lookup) {
        lookups.store(siteId, lookup);
    }

    /** The lookup of the newest publication, empty before the first deployment site is published. */
    public Optional<DeploymentLogLinkLookup> current() {
        Optional<Instant> newest = lookups.newestGeneratedAt();
        if (newest.isEmpty()) {
            return Optional.empty();
        }
        DeploymentLogLinkLookup cached = held;
        if (cached != null && cached.generatedAt().equals(newest.get())) {
            return Optional.of(cached);
        }
        Optional<DeploymentLogLinkLookup> read = lookups.newest();
        read.ifPresent(lookup -> held = lookup);
        return read;
    }

    /**
     * The lookup of the newest publication of one site, empty before that site is first published. Another
     * site's lookup is not this site's: the pages and their paths are each site's own.
     */
    public Optional<DeploymentLogLinkLookup> ofSite(String siteId) {
        Optional<Instant> newest = lookups.generatedAtOf(siteId);
        if (newest.isEmpty()) {
            return Optional.empty();
        }
        DeploymentLogLinkLookup cached = heldBySite.get(siteId);
        if (cached != null && cached.generatedAt().equals(newest.get())) {
            return Optional.of(cached);
        }
        Optional<DeploymentLogLinkLookup> read = lookups.of(siteId);
        read.ifPresent(lookup -> heldBySite.put(siteId, lookup));
        return read;
    }
}
