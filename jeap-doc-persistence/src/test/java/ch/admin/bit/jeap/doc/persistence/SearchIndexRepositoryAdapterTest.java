package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.port.PublishedSearchIndex;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Limit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the adapter decides itself around the queries Spring Data derives. The custom query for abandoned runs
 * and the round trip of a published run are {@code SearchIndexRepositoryAdapterIT}.
 */
class SearchIndexRepositoryAdapterTest {

    private static final Instant NOW = Instant.parse("2026-09-08T09:00:00Z");
    private static final String SITE = "orders-docs";

    private final SearchIndexJpaRepository rows = mock(SearchIndexJpaRepository.class);
    private final SearchIndexRepositoryAdapter adapter = new SearchIndexRepositoryAdapter(rows);

    /**
     * Only a published run is served - a run that is still going or that failed is not something to serve -
     * and the newest of them is the current one. A run whose record count is not known counts none.
     */
    @Test
    void currentOf_thenTheNewestPublishedRun() {
        when(rows.findBySiteAndStateOrderByIdDesc(SITE, SearchIndexState.PUBLISHED, Limit.of(1)))
                .thenReturn(List.of(published(7L, null)));

        assertThat(adapter.currentOf(SITE)).get().satisfies(index -> {
            assertThat(index.id()).isEqualTo(7L);
            assertThat(index.records()).isZero();
        });
    }

    /**
     * The index that was current a moment ago has to outlive the swap. Every file the indexer writes carries a
     * content hash in its name, so a reader whose browser holds the old manifest is still asking for chunks
     * that exist only under the old prefix.
     */
    @Test
    void supersededOf_thenTheNewestAreKeptAndTheRestAreOfferedForRemoval() {
        when(rows.findBySiteAndStateOrderByIdDesc(eq(SITE), eq(SearchIndexState.PUBLISHED), any()))
                .thenReturn(List.of(published(3L, 100), published(2L, 100), published(1L, 100)));

        assertThat(adapter.supersededOf(SITE, 2)).extracting(PublishedSearchIndex::id)
                .describedAs("the current one and the one it replaced are kept").containsExactly(1L);
        assertThat(adapter.supersededOf(SITE, 3)).isEmpty();
        assertThat(adapter.supersededOf(SITE, 4)).isEmpty();
    }

    /**
     * The generator's output can be a thousand lines of stack. The row is kept, so what is stored is the end of
     * it - the part that says what went wrong - and the whole transcript stays in the instance's log.
     */
    @Test
    void failed_whenTheReasonIsEnormous_thenTheEndIsKept() {
        SearchIndexEntity running = running(5L);
        when(rows.getReferenceById(5L)).thenReturn(running);

        adapter.failed(5L, "x".repeat(SearchIndexRepositoryAdapter.MAX_FAILURE_REASON * 2) + "the real reason",
                NOW.plusSeconds(10));

        assertThat(running.getState()).isEqualTo(SearchIndexState.FAILED);
        assertThat(running.getFinishedAt()).isEqualTo(NOW.plusSeconds(10));
        assertThat(running.getFailureReason()).hasSize(SearchIndexRepositoryAdapter.MAX_FAILURE_REASON)
                .endsWith("the real reason");
    }

    @Test
    void failed_whenTheReasonFits_thenItIsKeptAsItIs() {
        SearchIndexEntity first = running(6L);
        SearchIndexEntity second = running(7L);
        when(rows.getReferenceById(6L)).thenReturn(first);
        when(rows.getReferenceById(7L)).thenReturn(second);

        adapter.failed(6L, "the indexer exited with 1", NOW);
        adapter.failed(7L, null, NOW);

        assertThat(first.getFailureReason()).isEqualTo("the indexer exited with 1");
        assertThat(second.getFailureReason()).isNull();
    }

    private static SearchIndexEntity running(long id) {
        SearchIndexEntity entity = new SearchIndexEntity();
        entity.setId(id);
        entity.setSite(SITE);
        entity.setState(SearchIndexState.RUNNING);
        entity.setStartedAt(NOW);
        return entity;
    }

    private static SearchIndexEntity published(long id, Integer records) {
        SearchIndexEntity entity = running(id);
        entity.setState(SearchIndexState.PUBLISHED);
        entity.setObjectPrefix(SITE + "/search/" + id);
        entity.setRecords(records);
        entity.setFinishedAt(NOW.plusSeconds(30));
        return entity;
    }
}
