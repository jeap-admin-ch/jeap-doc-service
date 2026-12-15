package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.db.tx.ReadReplicaAwareTransactionManager;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Records, for every connection the calling thread takes, whether it was taken under the decision to route to
 * the read replica - the decision the replica's data source acts on.
 * <p>
 * It wraps the data sources of the shared test context, so that {@link DisplayReadsAdapterIT} needs no context
 * of its own. Nothing is recorded outside {@link #routingOf}, and only on the thread that called it.
 */
@TestConfiguration(proxyBeanMethods = false)
class ReplicaRoutingRecorder {

    private static final ThreadLocal<List<Boolean>> ROUTED = new ThreadLocal<>();

    /** Work that may throw, such as a reflective call. */
    interface Work {
        void run() throws Exception;
    }

    /** Whether each connection the work took was routed to the replica, in order. */
    static List<Boolean> routingOf(Work work) throws Exception {
        List<Boolean> routed = new ArrayList<>();
        ROUTED.set(routed);
        try {
            work.run();
        } finally {
            ROUTED.remove();
        }
        return routed;
    }

    @Bean
    static BeanPostProcessor recordingDataSource() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                return bean instanceof DataSource dataSource && !(bean instanceof Recording)
                        ? new Recording(dataSource) : bean;
            }
        };
    }

    static final class Recording extends DelegatingDataSource {

        Recording(DataSource target) {
            super(target);
        }

        @Override
        public Connection getConnection() throws SQLException {
            List<Boolean> routed = ROUTED.get();
            if (routed != null) {
                routed.add(ReadReplicaAwareTransactionManager.routeTopLevelTransactionToReadReplica());
            }
            return super.getConnection();
        }
    }
}
