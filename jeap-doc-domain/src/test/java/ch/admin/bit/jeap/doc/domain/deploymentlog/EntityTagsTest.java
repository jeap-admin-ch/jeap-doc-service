package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EntityTagsTest {

    /** The header quotes a tag, the bodies of the docs API list it without the quotes. */
    @Test
    void same_whenOneIsQuotedAndTheOtherIsNot_thenTheyAreTheSame() {
        assertThat(EntityTags.same("\"sha256:ab\"", "sha256:ab")).isTrue();
    }

    @Test
    void same_whenTheValuesDiffer_thenTheyAreNotTheSame() {
        assertThat(EntityTags.same("\"sha256:ab\"", "\"sha256:cd\"")).isFalse();
    }

    @Test
    void same_whenEitherIsNull_thenTheyAreNotTheSame() {
        assertThat(EntityTags.same(null, "sha256:ab")).isFalse();
        assertThat(EntityTags.same("sha256:ab", null)).isFalse();
        assertThat(EntityTags.same(null, null)).isFalse();
    }

    @Test
    void same_whenOneIsWeak_thenTheValueIsCompared() {
        assertThat(EntityTags.same("W/\"sha256:ab\"", "sha256:ab")).isTrue();
    }
}
