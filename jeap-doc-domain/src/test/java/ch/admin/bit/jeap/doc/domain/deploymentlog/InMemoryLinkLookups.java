package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;

import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** The stored lookups, in memory, answering like the database version does. */
public final class InMemoryLinkLookups implements DeploymentLogLinkLookupRepository {

    private final Map<String, DeploymentLogLinkLookup> bySite = new ConcurrentHashMap<>();
    private final AtomicInteger reads = new AtomicInteger();
    private volatile RuntimeException failure;

    @Override
    public void store(String siteId, DeploymentLogLinkLookup lookup) {
        failIfAsked();
        bySite.merge(siteId, lookup, (stored, next) -> next.generatedAt().isBefore(stored.generatedAt()) ? stored : next);
    }

    @Override
    public Optional<Instant> newestGeneratedAt() {
        failIfAsked();
        return newestLookup().map(DeploymentLogLinkLookup::generatedAt);
    }

    @Override
    public Optional<DeploymentLogLinkLookup> newest() {
        failIfAsked();
        reads.incrementAndGet();
        return newestLookup();
    }

    @Override
    public Optional<Instant> generatedAtOf(String siteId) {
        failIfAsked();
        return Optional.ofNullable(bySite.get(siteId)).map(DeploymentLogLinkLookup::generatedAt);
    }

    @Override
    public Optional<DeploymentLogLinkLookup> of(String siteId) {
        failIfAsked();
        reads.incrementAndGet();
        return Optional.ofNullable(bySite.get(siteId));
    }

    /** How often a whole lookup was read. */
    public int reads() {
        return reads.get();
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    private Optional<DeploymentLogLinkLookup> newestLookup() {
        return bySite.values().stream().max(Comparator.comparing(DeploymentLogLinkLookup::generatedAt));
    }

    private void failIfAsked() {
        if (failure != null) {
            throw failure;
        }
    }
}
