package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.BuildState;
import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.PartKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Limit;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the adapter decides itself around the queries Spring Data derives: which outcomes count, what an outcome
 * writes onto the row and how limits are clamped. The custom statements are {@code
 * DocumentationBuildRepositoryAdapterIT}.
 */
class DocumentationBuildRepositoryAdapterTest {

    private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
    private static final String SITE = "orders-docs";
    private static final PartKey SHELL = PartKey.shellOf(SITE);

    private final DocumentationBuildJpaRepository rows = mock(DocumentationBuildJpaRepository.class);
    private final DocumentationPublishedPartJpaRepository publishedParts =
            mock(DocumentationPublishedPartJpaRepository.class);
    private final DocumentationBuildRepositoryAdapter adapter =
            new DocumentationBuildRepositoryAdapter(rows, publishedParts);

    @BeforeEach
    void saveReturnsTheRow() {
        when(rows.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * The freshness question, which the last publication cannot answer any more: a part whose content has not
     * moved is never generated, so a site nobody changes goes days without a publication and is nonetheless
     * being looked at every hour. A skip is one of the two outcomes that mean "this part is up to date"; a
     * failure is not.
     */
    @Test
    @SuppressWarnings("unchecked")
    void lastCheckAt_thenASkipCountsAndAFailureDoesNot() {
        ArgumentCaptor<Collection<BuildState>> states = ArgumentCaptor.forClass(Collection.class);
        when(rows.findFirstBySiteAndStateInOrderByIdDesc(eq(SITE), states.capture()))
                .thenReturn(Optional.of(build(1L, BuildState.SKIPPED, NOW)));

        assertThat(adapter.lastCheckAt(SITE)).contains(NOW);
        assertThat(states.getValue()).containsExactlyInAnyOrder(BuildState.SUCCEEDED, BuildState.SKIPPED);
    }

    /**
     * A skipped build publishes nothing and takes nothing away: the part goes on being served by the build that
     * last changed it. A skip that recorded an object prefix would point the reader at a publication that was
     * never uploaded.
     */
    @Test
    void skipped_thenNothingIsPublished() {
        DocumentationBuildEntity running = build(2L, BuildState.RUNNING, null);
        when(rows.findById(2L)).thenReturn(Optional.of(running));

        DocumentationBuild recorded = adapter.skipped(2L, NOW);

        assertThat(recorded.state()).isEqualTo(BuildState.SKIPPED);
        assertThat(recorded.finishedAt()).isEqualTo(NOW);
        assertThat(recorded.objectPrefix()).describedAs("nothing was uploaded, so nothing is pointed at").isNull();
    }

    @Test
    void aborted_thenTheBuildIsNeitherFailedNorPublished() {
        when(rows.findById(3L)).thenReturn(Optional.of(build(3L, BuildState.RUNNING, null)));

        DocumentationBuild recorded = adapter.aborted(3L, "the instance was stopping", NOW);

        assertThat(recorded.state()).isEqualTo(BuildState.ABORTED);
        assertThat(recorded.failureReason()).isEqualTo("the instance was stopping");
        assertThat(recorded.finishedAt()).isEqualTo(NOW);
        assertThat(recorded.objectPrefix()).isNull();
    }

    /**
     * A build whose lease lapsed may be marked ABANDONED by another instance while it is still running. If it
     * succeeds after all, the row must not keep a reason saying its instance stopped - that is the false
     * evidence an operator reads in the one table they read.
     */
    @Test
    void succeeded_whenAnotherInstanceHadGivenUpOnIt_thenTheFailureReasonIsGone() {
        DocumentationBuildEntity abandoned = build(4L, BuildState.ABANDONED, NOW);
        abandoned.setFailureReason("the instance building it stopped");
        when(rows.findById(4L)).thenReturn(Optional.of(abandoned));

        DocumentationBuild recorded = adapter.succeeded(4L, "sites/orders-docs/4", 5, 500, 50, "digest",
                NOW.plusSeconds(60));

        assertThat(recorded.state()).isEqualTo(BuildState.SUCCEEDED);
        assertThat(recorded.failureReason()).isNull();
        assertThat(recorded.objectPrefix()).isEqualTo("sites/orders-docs/4");
    }

    /**
     * A generator that fails can write a thousand lines of bundler stack, and the row is kept for as long as
     * the history retention says. What is stored is the end of it - the whole transcript is in the log.
     */
    @Test
    void failed_whenTheReasonIsEnormous_thenTheEndOfItIsKeptAndTheRowSaysSo() {
        when(rows.findById(5L)).thenReturn(Optional.of(build(5L, BuildState.RUNNING, null)));
        String reason = "x".repeat(50_000) + "the line that actually says what went wrong";

        DocumentationBuild recorded = adapter.failed(5L, reason, NOW);

        assertThat(recorded.state()).isEqualTo(BuildState.FAILED);
        assertThat(recorded.failureReason())
                .hasSizeLessThanOrEqualTo(DocumentationBuildRepositoryAdapter.MAX_FAILURE_REASON)
                .contains("truncated")
                .endsWith("the line that actually says what went wrong");
    }

    @Test
    void shortened_whenTheReasonFits_thenItIsKeptAsItIs() {
        assertThat(DocumentationBuildRepositoryAdapter.shortened("npm exited with 1")).isEqualTo("npm exited with 1");
        assertThat(DocumentationBuildRepositoryAdapter.shortened(null)).isNull();
    }

    /**
     * Cutting between the halves of a surrogate pair leaves an unpaired surrogate, which PostgreSQL refuses when
     * it encodes to UTF-8. Whether the database takes the result is {@code
     * DocumentationBuildRepositoryAdapterIT.failed_whenTheReasonIsFullOfEmoji_thenItIsStillStored}.
     */
    @Test
    void shortened_whenTheCutFallsInsideASurrogatePair_thenItMovesPastIt() {
        String emoji = "\uD83D\uDCC4";
        String odd = "a" + emoji.repeat(20_000);
        String even = emoji.repeat(20_000);

        for (String reason : List.of(odd, even)) {
            String shortened = DocumentationBuildRepositoryAdapter.shortened(reason);
            String kept = shortened.substring(shortened.indexOf('\n') + 1);
            assertThat(Character.isLowSurrogate(kept.charAt(0))).describedAs("starts on a low surrogate").isFalse();
            assertThat(kept).endsWith(emoji);
        }
    }

    /**
     * The ones to keep are skipped, a bounded window after them is read, and a build without objects is not
     * offered for removal.
     */
    @Test
    void prefixesBeyondRetention_thenOnlyTheOnesPastTheKeptOnesThatNameObjects() {
        ArgumentCaptor<Limit> limit = ArgumentCaptor.forClass(Limit.class);
        when(rows.findBySiteAndPartAndStateOrderByIdDesc(eq(SITE), eq(SHELL.part()), eq(BuildState.SUCCEEDED),
                limit.capture())).thenReturn(List.of(
                published(9L, "sites/9"), published(8L, "sites/8"), published(7L, "sites/7"),
                published(6L, "sites/6"), published(5L, null), published(4L, " "), published(3L, "sites/3")));

        assertThat(adapter.prefixesBeyondRetention(SHELL, 3)).containsExactly("sites/6", "sites/3");
        assertThat(limit.getValue().max()).isEqualTo(3 + 50);

        assertThat(adapter.prefixesBeyondRetention(SHELL, -1)).hasSize(5);
        assertThat(limit.getValue().max()).describedAs("a negative retention keeps nothing").isEqualTo(50);
    }

    /**
     * A limit of zero is not a query Spring Data accepts and is not something a caller means either - the API
     * clamps it as well, and this is the last place that can.
     */
    @Test
    void recent_whenTheLimitIsNotPositive_thenOneBuildRatherThanAnError() {
        ArgumentCaptor<Limit> limit = ArgumentCaptor.forClass(Limit.class);
        when(rows.findBySiteOrderByIdDesc(eq(SITE), limit.capture())).thenReturn(List.of(published(1L, "p")));
        when(rows.findBySiteAndPartOrderByIdDesc(eq(SITE), eq(SHELL.part()), limit.capture()))
                .thenReturn(List.of(published(1L, "p")));

        assertThat(adapter.recent(SITE, 0)).hasSize(1);
        assertThat(adapter.recentOf(SHELL, -3)).hasSize(1);

        assertThat(limit.getAllValues()).extracting(Limit::max).containsExactly(1, 1);
    }

    /**
     * The identifiers come from one sequence shared by every site, so reading a build by its identifier alone
     * would let the URL of one site answer with a build of another.
     */
    @Test
    void find_thenTheBuildIsLookedUpWithinItsSite() {
        when(rows.findByIdAndSite(6L, SITE)).thenReturn(Optional.of(build(6L, BuildState.RUNNING, null)));

        assertThat(adapter.find(SITE, 6L)).isPresent();
        assertThat(adapter.find("not-the-owner", 6L)).isEmpty();
    }

    private static DocumentationBuildEntity build(long id, BuildState state, Instant finishedAt) {
        DocumentationBuildEntity entity = new DocumentationBuildEntity();
        entity.setId(id);
        entity.setSite(SITE);
        entity.setPart(SHELL.part());
        entity.setTrigger(BuildTrigger.IMPORT);
        entity.setState(state);
        entity.setStartedAt(NOW.minusSeconds(60));
        entity.setFinishedAt(finishedAt);
        entity.setInstance("doc-service-1");
        entity.setContentDigest("digest");
        return entity;
    }

    private static DocumentationBuildEntity published(long id, String objectPrefix) {
        DocumentationBuildEntity entity = build(id, BuildState.SUCCEEDED, NOW);
        entity.setObjectPrefix(objectPrefix);
        return entity;
    }
}
