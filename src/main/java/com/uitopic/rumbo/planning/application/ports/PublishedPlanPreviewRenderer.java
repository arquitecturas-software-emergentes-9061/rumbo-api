package com.uitopic.rumbo.planning.application.ports;

import com.uitopic.rumbo.planning.domain.repositories.FloorPlanVersionRepository.Original;
import java.util.Optional;

public interface PublishedPlanPreviewRenderer {
  Optional<byte[]> png(Original original);
}
