package ch.admin.bit.jeap.doc.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * The driving adapter: the REST API, the security of the service and the documentation it serves.
 * <p>
 * The service's default properties are <b>not</b> declared here with {@code @PropertySource} - that is applied
 * when this class is parsed, too late for a value read while the environment is prepared. They are contributed
 * by {@link DocDefaultPropertiesEnvironmentPostProcessor} instead.
 */
@AutoConfiguration
// The filter keeps a test's own configuration classes out of the scan, as @SpringBootApplication does.
@ComponentScan(excludeFilters = @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class))
public class DocWebConfiguration {
}
