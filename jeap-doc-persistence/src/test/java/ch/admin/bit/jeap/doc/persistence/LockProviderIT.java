package ch.admin.bit.jeap.doc.persistence;

import net.javacrumbs.shedlock.core.ExtensibleLockProvider;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.locks.LockSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The scheduled jobs of the doc service run on one instance at a time, which rests on a table this repository
 * creates and a provider that expects it to look exactly so.
 * <p>
 * Nothing else would notice a wrong column: the lock is taken at night, on one instance, and a provider that
 * cannot write its table fails there and not here. So it is taken here, against the real database.
 */
class LockProviderIT extends PostgresTestContainerBase {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * What the keep-alive does every half lease, against the real table: it is our schema the extension writes
     * to, and a column it could not update would leave the build running without a lock.
     */
    @Test
    void extend_thenTheLeaseMovesOutInTheDatabase() {
        String name = "a-long-running-job";
        LockConfiguration configuration = new LockConfiguration(Instant.now(), name,
                Duration.ofMinutes(1), Duration.ZERO);

        SimpleLock held = extensibleProvider().lock(configuration).orElseThrow();
        Instant beforeExtension = lockUntilOf(name);

        SimpleLock extended = held.extend(Duration.ofMinutes(10), Duration.ZERO).orElseThrow();

        assertThat(lockUntilOf(name)).isAfter(beforeExtension);
        assertThat(extensibleProvider().lock(configuration)).isEmpty();
        extended.unlock();
    }

    /**
     * The other half of the same fact: once nothing extends it any more - the instance holding it was killed -
     * the lock is free again within its lease, and not within the longest a build could have taken.
     */
    @Test
    void lock_whenNothingExtendsItAnyMore_thenItIsFreeAfterItsLease() {
        Duration lease = Duration.ofMillis(500);
        LockConfiguration configuration = new LockConfiguration(Instant.now(), "a-job-of-an-instance-that-died",
                lease, Duration.ZERO);

        // Through the underlying provider, so that nothing keeps it alive: this is the lock row a killed
        // instance leaves behind.
        extensibleProvider().lock(configuration).orElseThrow();
        assertThat(extensibleProvider().lock(configuration)).isEmpty();

        // Waited for as a condition rather than for a duration: the lease is timed by the database's clock,
        // which is not this JVM's.
        SimpleLock afterTheLease = awaitLock(configuration, Duration.ofSeconds(20));

        afterTheLease.unlock();
    }

    /**
     * Takes the lock as soon as it can be taken, or fails the test. Polling a real condition instead of sleeping
     * for a guessed duration is what keeps this from being slow on a fast machine and flaky on a loaded one.
     */
    private SimpleLock awaitLock(LockConfiguration configuration, Duration atMost) {
        long deadline = System.nanoTime() + atMost.toNanos();
        while (System.nanoTime() < deadline) {
            Optional<SimpleLock> taken = extensibleProvider().lock(configuration);
            if (taken.isPresent()) {
                return taken.get();
            }
            LockSupport.parkNanos(Duration.ofMillis(50).toNanos());
        }
        throw new AssertionError("The lock was still held " + atMost + " after its lease ran out.");
    }

    private ExtensibleLockProvider extensibleProvider() {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbcTemplate)
                .usingDbTime()
                .build());
    }

    private Instant lockUntilOf(String name) {
        return jdbcTemplate.queryForObject("select lock_until from shedlock where name = ?", Instant.class, name);
    }
}
