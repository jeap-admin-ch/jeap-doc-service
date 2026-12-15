package ch.admin.bit.jeap.doc.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.ScheduledExecutorService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * That the scheduled tasks of the doc service run on Spring Boot's scheduler, with the pool the default
 * properties ask for - and not on the lock keep-alive thread.
 * <p>
 * Boot declares its scheduler only while the context holds no {@code ScheduledExecutorService}. The keep-alive
 * executor of the lock provider used to be one, so Boot stood down, every scheduled task fell back to that one
 * thread, and a build asked for during the imports was first looked for when the last import had ended. This
 * is the test that would have caught it.
 */
class SchedulingIT extends DocServiceIntegrationTestBase {

    @Autowired
    private ApplicationContext context;

    @Test
    void theSchedulerIsSpringBootsThreadPool_andNoScheduledExecutorServiceStandsInForIt() {
        assertThat(context.getBean(TaskScheduler.class)).isInstanceOf(ThreadPoolTaskScheduler.class);
        assertThat(context.getBeansOfType(ScheduledExecutorService.class))
                .as("a ScheduledExecutorService bean would make Boot stand its scheduler down")
                .isEmpty();
        assertThat(((ThreadPoolTaskScheduler) context.getBean(TaskScheduler.class)).getPoolSize())
                .as("spring.task.scheduling.pool.size takes effect")
                .isGreaterThan(1);
    }
}
