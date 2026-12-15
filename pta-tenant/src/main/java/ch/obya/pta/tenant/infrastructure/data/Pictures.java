package ch.obya.pta.tenant.infrastructure.data;

import java.util.Optional;

/**
 * What the stores read from a picture. Its header is read directly, without ImageIO: the native image has no AWT
 * (nor the system libraries it needs).
 */
public final class Pictures {

    private Pictures() {
    }

    /** A picture's width and height, read from its header; absent for other files (and SVG) and broken pictures. */
    public static Optional<int[]> dimensions(String name, byte[] bytes) {
        try {
            if (name.endsWith(".png")) return png(bytes);
            if (name.endsWith(".jpg")) return jpeg(bytes);
            if (name.endsWith(".webp")) return webp(bytes);
        } catch (IndexOutOfBoundsException e) {
            // cut short: no size
        }
        return Optional.empty();
    }

    /** PNG: the signature, then the chunk IHDR, whose data starts with the width and height (4 bytes each, big-endian). */
    private static Optional<int[]> png(byte[] b) {
        if (!startsWith(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A) || !startsWith(b, 12, 'I', 'H', 'D', 'R')) {
            return Optional.empty();
        }
        return size(int32(b, 16), int32(b, 20));
    }

    /** JPEG: the segments after SOI up to a start of frame (SOF0..SOF15 but DHT, JPG and DAC), which holds the size. */
    private static Optional<int[]> jpeg(byte[] b) {
        if (!startsWith(b, 0, 0xFF, 0xD8)) return Optional.empty();
        var at = 2;
        while (at + 4 <= b.length) {
            if (u8(b, at) != 0xFF) return Optional.empty();
            var marker = u8(b, at + 1);
            if (marker == 0xFF) {
                // fill byte
                at++;
                continue;
            }
            if (marker == 0xD8 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                // no length
                at += 2;
                continue;
            }
            if (marker == 0xD9 || marker == 0xDA) return Optional.empty();
            var length = int16(b, at + 2);
            if (marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                // length, precision, height, width
                return size(int16(b, at + 7), int16(b, at + 5));
            }
            if (length < 2) return Optional.empty();
            at += 2 + length;
        }
        return Optional.empty();
    }

    /** WebP: RIFF....WEBP, then a chunk VP8 (lossy), VP8L (lossless) or VP8X (extended), each with the size its way. */
    private static Optional<int[]> webp(byte[] b) {
        if (!startsWith(b, 0, 'R', 'I', 'F', 'F') || !startsWith(b, 8, 'W', 'E', 'B', 'P')) return Optional.empty();
        if (startsWith(b, 12, 'V', 'P', '8', ' ')) {
            // frame tag (3 bytes), start code 9d 01 2a, then width and height on 14 bits each, little-endian
            if (!startsWith(b, 23, 0x9D, 0x01, 0x2A)) return Optional.empty();
            return size(int16le(b, 26) & 0x3FFF, int16le(b, 28) & 0x3FFF);
        }
        if (startsWith(b, 12, 'V', 'P', '8', 'L')) {
            // signature 2f, then width - 1 and height - 1 on 14 bits each, little-endian
            if (u8(b, 20) != 0x2F) return Optional.empty();
            var bits = u8(b, 21) | u8(b, 22) << 8 | u8(b, 23) << 16 | u8(b, 24) << 24;
            return size((bits & 0x3FFF) + 1, (bits >>> 14 & 0x3FFF) + 1);
        }
        if (startsWith(b, 12, 'V', 'P', '8', 'X')) {
            // flags (4 bytes), then canvas width - 1 and height - 1 on 3 bytes each, little-endian
            return size(int24le(b, 24) + 1, int24le(b, 27) + 1);
        }
        return Optional.empty();
    }

    private static Optional<int[]> size(int width, int height) {
        return width > 0 && height > 0 ? Optional.of(new int[]{width, height}) : Optional.empty();
    }

    private static boolean startsWith(byte[] b, int at, int... expected) {
        if (at + expected.length > b.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (u8(b, at + i) != expected[i]) return false;
        }
        return true;
    }

    private static int u8(byte[] b, int at) {
        return b[at] & 0xFF;
    }

    private static int int16(byte[] b, int at) {
        return u8(b, at) << 8 | u8(b, at + 1);
    }

    private static int int32(byte[] b, int at) {
        return int16(b, at) << 16 | int16(b, at + 2);
    }

    private static int int16le(byte[] b, int at) {
        return u8(b, at) | u8(b, at + 1) << 8;
    }

    private static int int24le(byte[] b, int at) {
        return u8(b, at) | u8(b, at + 1) << 8 | u8(b, at + 2) << 16;
    }
}
