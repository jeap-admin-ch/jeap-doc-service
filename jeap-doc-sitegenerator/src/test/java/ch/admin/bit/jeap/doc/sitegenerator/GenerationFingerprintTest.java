package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a release changes in the digest of every part: what the site generator turns content into, and not the
 * version of the doc service.
 */
class GenerationFingerprintTest {

    private static final String TEMPLATE = "a-template-hash";

    @Test
    void hashOf_thenTheSameInputsAlwaysGiveTheSameFingerprint() {
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, "24", true))
                .isEqualTo(GenerationFingerprint.hashOf(TEMPLATE, "24", true))
                .hasSize(64);
    }

    /** A change to the template - its files, its configuration, its lockfile - rebuilds every part. */
    @Test
    void hashOf_whenTheTemplateChanged_thenTheFingerprintDiffers() {
        assertThat(GenerationFingerprint.hashOf("another-template-hash", "24", true))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, "24", true));
    }

    @Test
    void hashOf_whenMinificationChanged_thenTheFingerprintDiffers() {
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, "24", false))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, "24", true));
    }

    /** The image takes Node's patch and minor releases often, and they do not change what the bundler emits. */
    @Test
    void nodeMajor_thenOnlyAMajorReleaseOfNodeCounts() {
        assertThat(GenerationFingerprint.nodeMajor("24.18.0")).isEqualTo(GenerationFingerprint.nodeMajor("24.24.1"))
                .isEqualTo("24");
        assertThat(GenerationFingerprint.hashOf(TEMPLATE, GenerationFingerprint.nodeMajor("26.0.0"), true))
                .isNotEqualTo(GenerationFingerprint.hashOf(TEMPLATE, GenerationFingerprint.nodeMajor("24.24.1"), true));
    }

    /** An answer Node is not expected to give is still told apart from a real version, and from no answer. */
    @Test
    void nodeMajor_whenTheVersionHasNoMajor_thenTheWholeAnswer() {
        assertThat(GenerationFingerprint.nodeMajor("unknown")).isEqualTo("unknown");
        assertThat(GenerationFingerprint.nodeMajor(null)).isEqualTo("null");
    }

    /** Over every file the template installs, in one order, so that two instances of one release agree. */
    @Test
    void fingerprint_ofTheSiteTemplate_thenTheSameEveryTimeItIsComputed() throws IOException {
        String once = new SiteTemplate().fingerprint();

        assertThat(new SiteTemplate().fingerprint()).isEqualTo(once).hasSize(64);
    }

    /** The startup check hands over the version it asked Node for, so that Node is not asked twice. */
    @Test
    void get_withTheVersionTheStartupCheckReported_thenNodeIsNotAskedAgain() throws IOException {
        GenerationFingerprint generation = new GenerationFingerprint(new SiteTemplate(), new BuildProperties(),
                null, null);
        generation.nodeVersionIs("24.24.0");

        assertThat(generation.get()).isEqualTo(GenerationFingerprint.hashOf(new SiteTemplate().fingerprint(),
                "24", new BuildProperties().isMinify()));
    }
}
