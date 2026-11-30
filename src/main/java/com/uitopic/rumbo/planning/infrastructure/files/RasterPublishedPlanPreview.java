package com.uitopic.rumbo.planning.infrastructure.files;

import com.uitopic.rumbo.planning.application.ports.PublishedPlanPreviewRenderer;
import com.uitopic.rumbo.planning.domain.repositories.FloorPlanVersionRepository.Original;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

@Component
public class RasterPublishedPlanPreview implements PublishedPlanPreviewRenderer {
  private static final int MAX_SIDE = 1400;

  @Override
  public Optional<byte[]> png(Original original) {
    try {
      var image = switch (original.version().file().format()) {
        case PNG, JPEG -> readImage(original.bytes());
        case PDF -> renderFirstPage(original.bytes());
        case SVG -> null;
      };
      if (image == null) return Optional.empty();
      try (var output = new ByteArrayOutputStream()) {
        return ImageIO.write(image, "png", output) ? Optional.of(output.toByteArray()) : Optional.empty();
      }
    } catch (IOException | IllegalArgumentException ex) {
      return Optional.empty();
    }
  }

  private BufferedImage readImage(byte[] bytes) throws IOException {
    try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) return null;
      var reader = readers.next();
      try {
        reader.setInput(input, true, true);
        int side = Math.max(reader.getWidth(0), reader.getHeight(0));
        if (side < 1 || side > 8192) return null;
        int step = (side + MAX_SIDE - 1) / MAX_SIDE;
        var parameters = reader.getDefaultReadParam();
        parameters.setSourceSubsampling(step, step, 0, 0);
        return reader.read(0, parameters);
      } finally {
        reader.dispose();
      }
    }
  }

  private BufferedImage renderFirstPage(byte[] bytes) throws IOException {
    try (var document = Loader.loadPDF(bytes)) {
      if (document.getNumberOfPages() != 1 || document.isEncrypted()) return null;
      var bounds = document.getPage(0).getCropBox();
      float side = Math.max(bounds.getWidth(), bounds.getHeight());
      if (!Float.isFinite(side) || side <= 0) return null;
      return new PDFRenderer(document).renderImage(0, Math.min(2, MAX_SIDE / side));
    }
  }
}
