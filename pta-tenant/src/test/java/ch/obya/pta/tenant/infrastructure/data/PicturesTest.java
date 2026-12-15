package ch.obya.pta.tenant.infrastructure.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/** A picture's size from its header, as ImageIO reads it (on the JVM; the native image has no ImageIO). */
class PicturesTest {

    private static byte[] picture(String format, int width, int height) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, out)).isTrue();
        return out.toByteArray();
    }

    private static byte[] bytes(int... values) {
        var b = new byte[values.length];
        for (int i = 0; i < values.length; i++) b[i] = (byte) values[i];
        return b;
    }

    @Test
    void png_and_jpeg_have_their_size() throws IOException {
        assertThat(Pictures.dimensions("banner.png", picture("png", 640, 213))).hasValueSatisfying(d -> assertThat(d).containsExactly(640, 213));
        assertThat(Pictures.dimensions("banner-1.jpg", picture("jpg", 1920, 1080))).hasValueSatisfying(d -> assertThat(d).containsExactly(1920, 1080));
        assertThat(Pictures.dimensions("logo.jpg", picture("jpg", 1, 3))).hasValueSatisfying(d -> assertThat(d).containsExactly(1, 3));
    }

    @Test
    void webp_has_its_size_lossy_lossless_or_extended() {
        // VP8: frame tag, start code 9d 01 2a, width 300 and height 200 (14 bits, little-endian)
        var lossy = bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' ', 0, 0, 0, 0,
                0, 0, 0, 0x9D, 0x01, 0x2A, 300 & 0xFF, 300 >> 8, 200 & 0xFF, 200 >> 8);
        assertThat(Pictures.dimensions("a.webp", lossy)).hasValueSatisfying(d -> assertThat(d).containsExactly(300, 200));
        // VP8L: signature 2f, width - 1 = 99 and height - 1 = 49 on 14 bits each
        var bits = 99 | 49 << 14;
        var lossless = bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', 'L', 0, 0, 0, 0,
                0x2F, bits & 0xFF, bits >> 8 & 0xFF, bits >> 16 & 0xFF, bits >> 24 & 0xFF);
        assertThat(Pictures.dimensions("b.webp", lossless)).hasValueSatisfying(d -> assertThat(d).containsExactly(100, 50));
        // VP8X: flags, canvas width - 1 = 1999 and height - 1 = 999 on 3 bytes each
        var extended = bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', 'X', 0, 0, 0, 0,
                0, 0, 0, 0, 1999 & 0xFF, 1999 >> 8, 0, 999 & 0xFF, 999 >> 8, 0);
        assertThat(Pictures.dimensions("c.webp", extended)).hasValueSatisfying(d -> assertThat(d).containsExactly(2000, 1000));
    }

    @Test
    void other_files_and_broken_pictures_have_none() throws IOException {
        var png = picture("png", 10, 10);
        assertThat(Pictures.dimensions("logo.svg", "<svg/>".getBytes())).isEmpty();
        assertThat(Pictures.dimensions("theme.css", png)).isEmpty();
        assertThat(Pictures.dimensions("fake.png", "not a picture".getBytes())).isEmpty();
        assertThat(Pictures.dimensions("short.png", Arrays.copyOf(png, 18))).isEmpty();
        assertThat(Pictures.dimensions("short.jpg", Arrays.copyOf(picture("jpg", 10, 10), 30))).isEmpty();
        assertThat(Pictures.dimensions("empty.webp", new byte[0])).isEmpty();
    }
}
