package ch.admin.bit.jeap.doc.markdown;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LastSeenEntryTest {

    @Test
    void lastSeen_thenAFenceOfJsonNamingTheComponent() {
        String written = new MarkdownWriter().lastSeen(new LastSeenEntry("Orders", "prod", "orders-service"))
                .text();

        assertThat(written).isEqualTo("""
                ```jeap-last-seen
                {"system": "Orders", "environment": "prod", "component": "orders-service"}
                ```
                """);
    }

    @Test
    void lastSeen_whenANameCarriesWhatJsonOrAFenceMeans_thenItStaysText() {
        String written = new MarkdownWriter().lastSeen(new LastSeenEntry("a \"quoted\" \\ name", "dev",
                "```\nend")).text();

        assertThat(written).contains("\"system\": \"a \\\"quoted\\\" \\\\ name\"")
                .contains("\"component\": \"```\\nend\"")
                .startsWith("````jeap-last-seen\n");
    }
}
