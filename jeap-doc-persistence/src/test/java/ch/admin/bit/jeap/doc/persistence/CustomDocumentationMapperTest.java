package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.custom.CustomPage;
import ch.admin.bit.jeap.doc.domain.custom.OrderHint;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>A page's placement is a hint on its row, not a second table.</b> {@code ChapterOrder} reads it back exactly
 * as the upload wrote it, and a page that named none reads back as {@link OrderHint#NONE}, the same as one
 * stored before the hint existed.
 */
class CustomDocumentationMapperTest {

    static Stream<OrderHint> hints() {
        return Stream.of(OrderHint.NONE,
                new OrderHint(2.5, OrderHint.Direction.BEFORE, "system-context-view"),
                new OrderHint(null, OrderHint.Direction.AFTER, "database-schema"),
                new OrderHint(3.0, null, null),
                new OrderHint(null, null, "glossary"));
    }

    @ParameterizedTest
    @MethodSource("hints")
    void aPagesHint_roundTripsThroughItsRow(OrderHint hint) {
        CustomPage page = new CustomPage("3-context-and-scope", "overview.md", "Overview", 1, false, hint);

        CustomPage read = CustomDocumentationMapper.toDomain(CustomDocumentationMapper.toEntity(7L, page));

        assertThat(read).isEqualTo(page);
    }
}
