package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class DeploymentLogConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DeploymentLogConfiguration.class))
            .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
            .withBean(Clock.class, Clock::systemUTC);

    /** An instance without deployment documentation has no OAuth2 client either, so it must ask for none. */
    @Test
    void whenTheUrlIsBlank_thenTheInstanceStartsWithNoDeploymentLogServiceConfigured() {
        runner.withPropertyValues("jeap.doc.deploymentlog.url=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(DeploymentLogUpstream.class).isConfigured()).isFalse();
                });
    }

    @Test
    void whenTheUrlIsNotAbsolute_thenTheStartupFails() {
        runner.withPropertyValues("jeap.doc.deploymentlog.url=deploymentlog/docs",
                        "jeap.doc.deploymentlog.client-registration=deployment-log")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void whenTheUrlHasNoClientRegistration_thenTheStartupFails() {
        runner.withPropertyValues("jeap.doc.deploymentlog.url=https://deploymentlog.example.com/deploymentlog")
                .run(context -> assertThat(context).hasFailed());
    }
}
