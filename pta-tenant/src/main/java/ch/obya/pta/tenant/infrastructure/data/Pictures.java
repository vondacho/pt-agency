package ch.obya.pta.tenant.infrastructure.data;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;

/** What the stores read from a picture. */
public final class Pictures {

    private Pictures() {
    }

    /** A picture's width and height, read from its header; absent for other files (and SVG). */
    public static Optional<int[]> dimensions(String name, byte[] bytes) {
        if (!name.matches(".*\\.(png|jpg|webp)$")) return Optional.empty();
        try (var input = javax.imageio.ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = javax.imageio.ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return Optional.empty();
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                return Optional.of(new int[]{reader.getWidth(0), reader.getHeight(0)});
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
