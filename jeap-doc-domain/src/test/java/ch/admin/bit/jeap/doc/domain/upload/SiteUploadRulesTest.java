package ch.admin.bit.jeap.doc.domain.upload;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A static site takes its own tree and nothing else, every other site the documentation of its systems and no
 * tree - and a site nobody configured takes nothing.
 */
class SiteUploadRulesTest {

    private static final String HANDBOOK = "handbook";

    private final SiteUploadRules rules;

    SiteUploadRulesTest() {
        SiteProperties.Site handbook = new SiteProperties.Site();
        handbook.setPerEnvironment(false);
        handbook.setContent(StaticSiteContent.SOURCE_ID);
        SiteProperties properties = new SiteProperties();
        properties.setSites(new LinkedHashMap<>(Map.of(Site.DEFAULT_SITE, new SiteProperties.Site(),
                HANDBOOK, handbook)));
        rules = DocumentationUploadServiceTest.siteUploadRulesOf(new DocumentationSites(properties));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "handbook, SITE_DOCS",
            "default,  SYSTEM_DOCS",
            "null,     COMPONENT_DOCS",
            "default,  LIBRARY_DOCS"
    })
    void requireTheSiteTakes_whenTheSiteTakesTheType_thenNothing(String site, DocumentationType type) {
        assertThatCode(() -> rules.requireTheSiteTakes(site, type)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            // a site whose content is the documentation of its systems has no tree of its own
            "default,  SITE_DOCS,      INVALID_PARAMETER_VALUE, site",
            "null,     SITE_DOCS,      INVALID_PARAMETER_VALUE, site",
            // and a static site documents no system
            "handbook, SYSTEM_DOCS,    INVALID_PARAMETER_VALUE, type",
            "handbook, COMPONENT_DOCS, INVALID_PARAMETER_VALUE, type",
            "catalog,  SYSTEM_DOCS,    UNKNOWN_SITE,            catalog"
    })
    void requireTheSiteTakes_whenItDoesNot_thenRefusedNamingWhy(String site, DocumentationType type,
                                                               InvalidUploadException.Code code, String named) {
        assertThatThrownBy(() -> rules.requireTheSiteTakes(site, type))
                .isInstanceOfSatisfying(InvalidUploadException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(code);
                    assertThat(e.getMessage()).contains(named);
                });
    }
}
