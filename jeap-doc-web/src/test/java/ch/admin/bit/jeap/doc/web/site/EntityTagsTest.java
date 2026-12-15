package ch.admin.bit.jeap.doc.web.site;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a reader already holds. Replaying the exact tag is the only shape a naive comparison gets right, so the
 * other shapes are what pin the rules: a list, a tag a proxy weakened or strengthened, and the wildcard - and the
 * negatives, so the comparison cannot degenerate into "any header means unchanged".
 */
class EntityTagsTest {

    private static final String SERVED = "W/\"v1\"";

    @ParameterizedTest(name = "If-None-Match [{0}] -> {1}")
    @CsvSource(delimiter = '|', value = {
            "W/\"v1\"             | true",
            "\"v1\"               | true",
            "\"other\", W/\"v1\"  | true",
            "\"other\",\"v1\"     | true",
            "*                    | true",
            "' * '                | true",
            "\"v2\"               | false",
            "W/\"v2\", \"v3\"     | false",
            "''                   | false",
            "'  '                 | false"})
    void unchanged_comparesEveryEntryWithoutTheWeakMarker(String ifNoneMatch, boolean unchanged) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.addHeader(HttpHeaders.IF_NONE_MATCH, ifNoneMatch);

        assertThat(EntityTags.unchanged(request, SERVED)).isEqualTo(unchanged);
    }

    @Test
    void unchanged_whenTheReaderHoldsNothing_thenTheDocumentIsSent() {
        assertThat(EntityTags.unchanged(new MockHttpServletRequest("GET", "/"), SERVED)).isFalse();
    }

    /** Weak, so that the container may compress the response; quoted whether the storage quoted it or not. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"abc123\" | W/\"abc123\"",
            "abc123     | W/\"abc123\""})
    void weak_thenTheStorageTagWeakenedAndQuoted(String storageTag, String weak) {
        assertThat(EntityTags.weak(storageTag)).isEqualTo(weak);
    }

    @Test
    void weak_whenTheStorageHasNoTag_thenNone() {
        assertThat(EntityTags.weak(null)).isNull();
    }
}
