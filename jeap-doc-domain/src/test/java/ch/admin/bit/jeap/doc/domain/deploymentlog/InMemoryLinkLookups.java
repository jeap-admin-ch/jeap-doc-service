package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/** The stored lookups, in memory, answering like the database version does. */
public final class InMemoryLinkLookups implements DeploymentLogLinkLookupRepository {

    private final Map<PartKey, Stored> byPart = new ConcurrentHashMap<>();
    private final AtomicInteger reads = new AtomicInteger();
    private volatile RuntimeException failure;

    private record Stored(long buildId, DeploymentLogLinkLookup lookup) {
    }

    @Override
    public void store(PartKey part, long buildId, DeploymentLogLinkLookup lookup) {
        failIfAsked();
        byPart.merge(part, new Stored(buildId, lookup),
                (stored, next) -> next.buildId() < stored.buildId() ? stored : next);
    }

    /** Stores a part's lookup under a build newer than any stored so far. */
    public void store(PartKey part, DeploymentLogLinkLookup lookup) {
        store(part, byPart.values().stream().mapToLong(Stored::buildId).max().orElse(0) + 1, lookup);
    }

    /** What the database does when the records of a part's builds are removed. */
    public void forget(PartKey part) {
        byPart.remove(part);
    }

    @Override
    public Optional<String> newestSite() {
        failIfAsked();
        return byPart.entrySet().stream()
                .max(Comparator.comparingLong(entry -> entry.getValue().buildId()))
                .map(entry -> entry.getKey().site());
    }

    @Override
    public Optional<String> versionOf(String siteId) {
        failIfAsked();
        Map<String, Long> builds = new TreeMap<>();
        byPart.forEach((part, stored) -> {
            if (part.site().equals(siteId)) {
                builds.put(part.part(), stored.buildId());
            }
        });
        return builds.isEmpty() ? Optional.empty() : Optional.of(builds.toString());
    }

    @Override
    public Optional<DeploymentLogLinkLookup> of(String siteId) {
        failIfAsked();
        reads.incrementAndGet();
        List<DeploymentLogLinkLookup> parts = byPart.entrySet().stream()
                .filter(entry -> entry.getKey().site().equals(siteId))
                .sorted(Comparator.comparing(entry -> !entry.getKey().isShell()))
                .map(entry -> entry.getValue().lookup())
                .collect(Collectors.toList());
        return parts.isEmpty() ? Optional.empty() : Optional.of(DeploymentLogLinkLookup.merged(parts));
    }

    /** How often a whole lookup was read. */
    public int reads() {
        return reads.get();
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    private void failIfAsked() {
        if (failure != null) {
            throw failure;
        }
    }
}
