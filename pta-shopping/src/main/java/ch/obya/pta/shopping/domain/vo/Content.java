package ch.obya.pta.shopping.domain.vo;

import java.util.UUID;
import java.util.regex.Pattern;

import ch.obya.pta.shopping.domain.util.ArticleProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * One thing a digital product gives access to: a file kept with it, or a link to a video hosted elsewhere.
 *
 * @param title       what the customer reads
 * @param url         for a link; null for a file
 * @param fileName    for a file: its name, as it was sent
 * @param contentType for a file: its type, from its first bytes
 * @param size        for a file, in bytes
 */
public record Content(UUID id, String title, String url, String fileName, String contentType, Long size) {

    /** At most this many per product. */
    public static final int MAX_COUNT = 20;
    public static final int MAX_FILE = 25 * 1024 * 1024;
    private static final Pattern LINK = Pattern.compile("^https://[^\\s/?#@]+\\.[^\\s/?#@]+([/?#]\\S*)?$");

    public Content {
        title = title == null ? "" : title.strip();
        var words = title;
        var link = url;
        ifThrow(() -> id == null, ArticleProblem.ContentInvalid.toException("A file or link has an id"));
        ifThrow(() -> words.isEmpty() || words.length() > 120, ArticleProblem.ContentInvalid.toException("A file or link has a title, of 120 characters at most"));
        ifThrow(() -> link != null && (link.length() > 500 || !LINK.matcher(link).matches()),
                ArticleProblem.ContentInvalid.toException("A video is linked by its address, starting with https://"));
        ifThrow(() -> link == null && (fileName == null || contentType == null || size == null),
                ArticleProblem.ContentInvalid.toException("A file has a name, a type and a size"));
    }

    public static Content link(String title, String url) {
        ifThrow(() -> url == null || url.isBlank(), ArticleProblem.ContentInvalid.toException("A video is linked by its address, starting with https://"));
        return new Content(UUID.randomUUID(), title, url.strip(), null, null, null);
    }

    /** A file about to be kept: its type is told by its first bytes, never by its name; titled by its name by default. */
    public static Content file(String title, String fileName, byte[] bytes) {
        ifThrow(() -> bytes == null || bytes.length == 0, ArticleProblem.ContentInvalid.toException("The file is empty"));
        ifThrow(() -> bytes.length > MAX_FILE, ArticleProblem.ContentInvalid.toException("A file is at most 25 MB"));
        var type = typeOf(bytes);
        ifThrow(() -> type == null, ArticleProblem.ContentInvalid.toException("A file is a PDF, an MP3 or M4A sound, an MP4 video, or a JPEG, PNG or WebP picture"));
        var name = fileName == null || fileName.isBlank() ? "file" : fileName.strip().replaceAll("[\\p{Cntrl}/\\\\\"]", "_");
        if (name.length() > 120) name = name.substring(name.length() - 120);
        var dot = name.lastIndexOf('.');
        return new Content(UUID.randomUUID(), title == null || title.isBlank() ? (dot > 0 ? name.substring(0, dot) : name) : title,
                null, name, type, (long) bytes.length);
    }

    public boolean isFile() {
        return url == null;
    }

    private static String typeOf(byte[] b) {
        if (b.length < 12) return null;
        if (b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') return "application/pdf";
        if ((b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "image/jpeg";
        if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (ascii(b, 0, "RIFF") && ascii(b, 8, "WEBP")) return "image/webp";
        // an ID3 tag, or an MPEG layer III frame at once
        if (ascii(b, 0, "ID3") || ((b[0] & 0xff) == 0xff && (b[1] & 0xe6) == 0xe2)) return "audio/mpeg";
        if (ascii(b, 4, "ftypM4A")) return "audio/mp4";
        // QuickTime (.mov) uses the same container: most browsers do not play it
        if (ascii(b, 4, "ftyp") && !ascii(b, 8, "qt  ")) return "video/mp4";
        return null;
    }

    private static boolean ascii(byte[] b, int from, String text) {
        for (int i = 0; i < text.length(); i++) if (b[from + i] != text.charAt(i)) return false;
        return true;
    }
}
