package ch.admin.bit.jeap.doc.web;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.upload.UploadProperties;
import ch.admin.bit.jeap.security.test.resource.configuration.ServletJeapAuthorizationConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import java.time.ZoneOffset;

/**
 * What the web slices need beyond the web layer: the semantic {@code hasRole(...)} expressions of the jEAP
 * security starter, for the system the service is configured as, and the beans the web components take from
 * other auto-configurations.
 * <p>
 * <b>A top-level class with no configuration annotation of its own</b>, taken in by the {@code @Import} of
 * {@link WebSliceTestBase} alone. Annotated, the component scan of {@code DocWebConfiguration}, which has no
 * type-exclude filter, would pick it up in every full context too, where its expression handler clashes with
 * the jEAP one. Nested in the base, the {@code @Configuration} it inherits would make it the slices' only
 * configuration, and no controller would be scanned.
 */
@EnableConfigurationProperties({UploadProperties.class, BuildProperties.class})
class WebSliceConfiguration extends ServletJeapAuthorizationConfig {

    WebSliceConfiguration(@Value("${jeap.security.oauth2.resourceserver.system-name}") String systemName,
                          ApplicationContext applicationContext) {
        super(systemName, applicationContext);
    }

    @Bean
    MeterRegistry meterRegistry() {
        return new SimpleMeterRegistry();
    }

    @Bean
    Clock clock() {
        return Clock.fixed(WebSliceTestBase.NOW, ZoneOffset.UTC);
    }
}
