package ch.admin.bit.jeap.doc.domain;

import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The standing build requests, in memory, for the tests in which more than one runner works the same queue.
 * <p>
 * The one thing it has to get right is what makes the database version correct: <b>claiming is atomic</b>, so
 * of two instances reaching the same part exactly one is told to build it.
 */
public class StandingBuildRequests implements DocumentationBuildRequestRepository {

    private final Map<PartKey, BuildRequest> pending = new ConcurrentHashMap<>();

    @Override
    public int requestAll(java.util.List<PartKey> parts, BuildTrigger trigger, Instant now,
                          Publication publication, boolean forced, Instant notifiedAt) {
        int created = 0;
        for (PartKey part : parts) {
            if (request(part, trigger, now, publication, forced, notifiedAt)) {
                created++;
            }
        }
        return created;
    }

    @Override
    public boolean request(PartKey part, BuildTrigger trigger, Instant now, Publication publication,
                           boolean forced, Instant notifiedAt) {
        BuildRequest standing = pending.putIfAbsent(part,
                new BuildRequest(part, now, trigger, publication, forced, notifiedAt));
        if (standing == null) {
            return true;
        }
        // Like the database version: the request keeps everything about who asked first, while an ask that may
        // not be skipped raises that flag on it, an ask belonging to a publication puts it into one, and the
        // earlier webhook notification is kept.
        Publication joined = standing.publication() == null ? publication : standing.publication();
        Instant notified = earlier(standing.notifiedAt(), notifiedAt);
        if ((forced && !standing.forced()) || joined != standing.publication()
            || notified != standing.notifiedAt()) {
            pending.replace(part, standing, new BuildRequest(standing.part(), standing.requestedAt(),
                    standing.trigger(), joined, forced || standing.forced(), notified));
        }
        return false;
    }

    private static Instant earlier(Instant one, Instant other) {
        if (one == null) {
            return other;
        }
        return other == null || !other.isBefore(one) ? one : other;
    }

    @Override
    public List<BuildRequest> pending() {
        List<BuildRequest> standing = new ArrayList<>(pending.values());
        standing.sort(Comparator.comparing(BuildRequest::requestedAt));
        return standing;
    }

    @Override
    public Optional<BuildRequest> claim(PartKey part) {
        return Optional.ofNullable(pending.remove(part));
    }

    @Override
    public Optional<Instant> pendingSince(String site) {
        return pending().stream()
                .filter(request -> request.part().site().equals(site))
                .map(BuildRequest::requestedAt)
                .findFirst();
    }

    @Override
    public int pendingCount(String site) {
        return (int) pending.keySet().stream().filter(part -> part.site().equals(site)).count();
    }
}
