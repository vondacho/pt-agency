package ch.obya.pta.training.domain;

import java.util.Map;
import java.util.Optional;

/**
 * A picture of an exercise, stored with it: JPEG, PNG or WebP, at most {@value #MAX_SIZE} bytes.
 *
 * @param name its file name within the exercise, e.g. {@code 3f2a….jpg}
 */
public record Picture(String name, String contentType, long size) {

    public static final long MAX_SIZE = 5L * 1024 * 1024;
    /** At most this many pictures per exercise. */
    public static final int MAX_COUNT = 6;
    private static final Map<String, String> EXTENSIONS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    /** The extension for a picture's content type; empty when the type is not a picture we keep. */
    public static Optional<String> extensionOf(String contentType) {
        if (contentType == null) return Optional.empty();
        return Optional.ofNullable(EXTENSIONS.get(contentType.split(";")[0].strip().toLowerCase(java.util.Locale.ROOT)));
    }

    /** Checks a picture about to be stored: its type and size. */
    public static Picture of(String name, String contentType, byte[] bytes) {
        var type = contentType == null ? "" : contentType.split(";")[0].strip().toLowerCase(java.util.Locale.ROOT);
        if (extensionOf(type).isEmpty()) throw new IllegalArgumentException("A picture is a JPEG, PNG or WebP image, not " + contentType + ".");
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("The picture is empty.");
        if (bytes.length > MAX_SIZE) throw new IllegalArgumentException("A picture is at most 5 MB.");
        if (!looksLike(type, bytes)) throw new IllegalArgumentException("The picture is not the " + type + " it claims to be.");
        return new Picture(name, type, bytes.length);
    }

    /** The file's first bytes match its type (a renamed file is refused). */
    private static boolean looksLike(String type, byte[] b) {
        return switch (type) {
            case "image/jpeg" -> b.length > 3 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8;
            case "image/png" -> b.length > 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            case "image/webp" -> b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E';
            default -> false;
        };
    }
}
