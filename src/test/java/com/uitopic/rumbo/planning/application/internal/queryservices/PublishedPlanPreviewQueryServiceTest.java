package com.uitopic.rumbo.planning.application.internal.queryservices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.uitopic.rumbo.planning.application.ports.PublishedPlanPreviewRenderer;
import com.uitopic.rumbo.planning.domain.model.valueobjects.PublishedMapSnapshot;
import com.uitopic.rumbo.planning.domain.repositories.FloorPlanVersionRepository;
import com.uitopic.rumbo.planning.domain.repositories.PublishedMapRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PublishedPlanPreviewQueryServiceTest {
  private final PublishedMapRepository maps = mock(PublishedMapRepository.class);
  private final FloorPlanVersionRepository files = mock(FloorPlanVersionRepository.class);
  private final PublishedPlanPreviewRenderer renderer = mock(PublishedPlanPreviewRenderer.class);
  private final PublishedPlanPreviewQueryService service = new PublishedPlanPreviewQueryService(maps, files, renderer);

  @Test
  void onlyReadsTheFileReferencedByTheCurrentPublishedMap() {
    var site = UUID.randomUUID();
    var version = UUID.randomUUID();
    var floor = UUID.randomUUID();
    var plan = UUID.randomUUID();
    var snapshot = new PublishedMapSnapshot(site, UUID.randomUUID(), version,
        List.of(new PublishedMapSnapshot.Plan(floor, plan, 10, 8, .1)), List.of(), List.of(), List.of());
    when(maps.findBySite(site)).thenReturn(Optional.of(snapshot));
    assertThat(service.preview(site, UUID.randomUUID(), plan)).isEmpty();
    assertThat(service.preview(site, version, UUID.randomUUID())).isEmpty();
    verifyNoInteractions(files, renderer);

    var original = mock(FloorPlanVersionRepository.Original.class);
    var preview = new byte[] {1, 2, 3};
    when(files.findOriginal(site, floor, plan)).thenReturn(Optional.of(original));
    when(renderer.png(original)).thenReturn(Optional.of(preview));
    assertThat(service.preview(site, version, plan)).contains(preview);
  }
}
