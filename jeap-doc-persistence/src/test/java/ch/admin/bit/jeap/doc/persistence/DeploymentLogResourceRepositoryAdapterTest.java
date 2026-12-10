package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind.CURRENT_STATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeploymentLogResourceRepositoryAdapterTest {

    @Test
    void readsSkipResourceKindsWrittenByANewerVersion() {
        DeploymentLogResourceJpaRepository rows = mock(DeploymentLogResourceJpaRepository.class);
        DeploymentLogResourceRepositoryAdapter adapter = new DeploymentLogResourceRepositoryAdapter(rows);
        DeploymentLogResourceRefView known = mock(DeploymentLogResourceRefView.class);
        when(known.getKind()).thenReturn(CURRENT_STATE.name());
        when(known.getResourceKey()).thenReturn("orders");
        when(known.getEtag()).thenReturn("tag");
        DeploymentLogResourceRefView future = mock(DeploymentLogResourceRefView.class);
        when(future.getKind()).thenReturn("FUTURE_KIND");
        DeploymentLogResourceEntity futureResource = new DeploymentLogResourceEntity();
        futureResource.setKind("FUTURE_KIND");
        when(rows.findByKindOrderByResourceKeyAsc(CURRENT_STATE.name())).thenReturn(List.of(future, known));
        when(rows.findRef(CURRENT_STATE.name(), "shipping")).thenReturn(Optional.of(future));
        when(rows.findOne(CURRENT_STATE.name(), "shipping")).thenReturn(Optional.of(futureResource));

        assertThat(adapter.findRefs(CURRENT_STATE)).containsExactly(new DeploymentLogResourceRef(CURRENT_STATE,
                "orders", "tag"));
        assertThat(adapter.findRef(CURRENT_STATE, "shipping")).isEmpty();
        assertThat(adapter.find(CURRENT_STATE, "shipping")).isEmpty();
    }
}
