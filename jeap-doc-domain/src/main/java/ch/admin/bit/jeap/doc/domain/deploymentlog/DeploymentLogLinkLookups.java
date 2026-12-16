package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the details read API links to: the pages of the deployment site as the newest publication of each of its
 * parts wrote them.
 * <p>
 * <b>Stored by the build, read by the API.</b> A build stores the lookup of the part it wrote once that part is
 * published, so the links lead to the pages the published site has. The API computes no plan.
 * <p>
 * <b>Held until a part changes.</b> A request reads the version of the stored lookups, which is one row, and reads
 * the lookups themselves only when that changed - also when another instance published a part.
 */
@Service
@RequiredArgsConstructor
public class DeploymentLogLinkLookups {

    private final DeploymentLogLinkLookupRepository lookups;

    private final Map<String, Held> heldBySite = new ConcurrentHashMap<>();

    /** Stores the lookup of a build of one part, after the part is published. */
    public void published(PartKey part, long buildId, DeploymentLogLinkLookup lookup) {
        lookups.store(part, buildId, lookup);
    }

    /**
     * The lookup of the site whose part was published last, empty before the first deployment site is published.
     * All deployment sites share the display limits, so they have the same pages.
     */
    public Optional<DeploymentLogLinkLookup> current() {
        return lookups.newestSite().flatMap(this::ofSite);
    }

    /**
     * The lookup of one site, empty before a part of it is first published. Another site's lookup is not this
     * site's: the pages and their paths are each site's own.
     */
    public Optional<DeploymentLogLinkLookup> ofSite(String siteId) {
        // Read before the lookup: a part stored in between makes the next request read again, rather than this
        // one holding an older lookup under a newer version.
        Optional<String> version = lookups.versionOf(siteId);
        if (version.isEmpty()) {
            return Optional.empty();
        }
        Held held = heldBySite.get(siteId);
        if (held != null && held.version().equals(version.get())) {
            return Optional.of(held.lookup());
        }
        Optional<DeploymentLogLinkLookup> read = lookups.of(siteId);
        read.ifPresent(lookup -> heldBySite.put(siteId, new Held(version.get(), lookup)));
        return read;
    }

    private record Held(String version, DeploymentLogLinkLookup lookup) {
    }
}
