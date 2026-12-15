package ch.admin.bit.jeap.doc.persistence;

import net.javacrumbs.shedlock.support.KeepAliveLockProvider;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DocPersistenceConfigurationTest {

    /**
     * A documentation build holds its lock for far longer than the lock is leased for, which only works because
     * the provider extends it in the background - so the wiring being lost would show up as two instances
     * building one site, half an hour into a deployment, and nowhere else.
     */
    @Test
    void lockProvider_isKeptAlive() {
        DocPersistenceConfiguration.LockKeepAliveThread keepAlive = new DocPersistenceConfiguration.LockKeepAliveThread();
        try {
            assertThat(new DocPersistenceConfiguration().lockProvider(mock(DataSource.class), keepAlive))
                    .isInstanceOf(KeepAliveLockProvider.class);
        } finally {
            keepAlive.destroy();
        }
    }
}
