package ch.obya.pta.tenant.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A business on the platform (a coach, a studio): its slug (the {@code X-PTA-Tenant} the services know it by), its
 * name, the host names its portals answer at, what it offers, its currency and its brand.
 *
 * @param id        the slug, immutable, e.g. {@code francois-marques}
 * @param hosts     the host names (without port) of its portals; a host may serve several portals
 * @param offerings what the portals show: appointments in the coaches' free slots, group classes, passes
 * @param demo      a demonstration business (made-up content): no online payment, and it may be removed
 */
public record Tenant(String id, String name, Status status, String currency, List<Host> hosts, Set<Offering> offerings,
                     Brand brand, boolean demo) {

    public static final Pattern SLUG = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");
    private static final Pattern HOST = Pattern.compile("^[a-z0-9](?:[a-z0-9.-]{0,251}[a-z0-9])?$");
    private static final Pattern PORT = Pattern.compile("^[0-9]{1,5}$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    public static final List<String> LANGUAGES = List.of("fr", "en", "es", "pt", "de");

    public enum Status {ACTIVE, SUSPENDED}

    /** The three portals of a business: its customers', its owner's and its coaches'. */
    public enum Portal {WWW, BACKOFFICE, WORKSPACE}

    public enum Offering {APPOINTMENTS, GROUP_CLASSES, PASSES}

    public record Host(String host, Portal portal) {
        public Host {
            host = Tenant.host(host);
            if (host == null || !HOST.matcher(host).matches()) throw invalid("host %s is not a host name", host);
            if (portal == null) throw invalid("host %s names no portal", host);
        }
    }

    /**
     * The brand the portals show (what an instance's {@code pta.brand.*} held).
     *
     * @param tagline         the header's words per language
     * @param links           footer links, label → URL, in their order
     * @param bannerPositions the part of each banner kept in view (CSS background-position), in their order
     */
    public record Brand(Map<String, String> tagline, Map<String, String> subline, String defaultLanguage,
                        List<String> languages, Contact contact, Map<String, String> links, Integer bannerSeconds,
                        List<String> bannerPositions) {
        public Brand {
            tagline = tagline == null ? Map.of() : Map.copyOf(tagline);
            subline = subline == null ? Map.of() : Map.copyOf(subline);
            languages = languages == null || languages.isEmpty() ? LANGUAGES : List.copyOf(languages);
            for (var language : languages) {
                if (!LANGUAGES.contains(language)) throw invalid("language %s is not offered (%s)", language, LANGUAGES);
            }
            defaultLanguage = defaultLanguage == null ? languages.getFirst() : defaultLanguage;
            if (!languages.contains(defaultLanguage)) throw invalid("default language %s is not among %s", defaultLanguage, languages);
            contact = contact == null ? new Contact(null, null, null, null) : contact;
            links = links == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(links));
            bannerSeconds = bannerSeconds == null ? 6 : Math.max(3, bannerSeconds);
            bannerPositions = bannerPositions == null ? List.of() : List.copyOf(bannerPositions);
        }
    }

    public record Contact(String place, String address, String email, String phone) {
    }

    public Tenant {
        if (id == null || !SLUG.matcher(id).matches()) throw invalid("tenant %s is not a slug (a-z, 0-9, -)", id);
        if (name == null || name.isBlank()) throw invalid("tenant %s has no name", id);
        status = status == null ? Status.ACTIVE : status;
        currency = currency == null ? "CHF" : currency.toUpperCase(Locale.ROOT);
        if (!CURRENCY.matcher(currency).matches()) throw invalid("currency %s is not an ISO code", currency);
        hosts = hosts == null ? List.of() : List.copyOf(new java.util.LinkedHashSet<>(hosts));
        offerings = offerings == null ? Set.of() : Set.copyOf(offerings);
        brand = brand == null ? new Brand(null, null, null, null, null, null, null, null) : brand;
    }

    public Tenant withId(String id) {
        return new Tenant(id, name, status, currency, hosts, offerings, brand, demo);
    }

    /**
     * A host as stored: lower case, without port. Only a port (digits) is dropped: anything else after a colon stays,
     * for the host name's check to refuse it (e.g. {@code www:example.ch}, a portal and a host in one).
     */
    public static String host(String host) {
        if (host == null) return null;
        var bare = host.strip().toLowerCase(Locale.ROOT);
        var colon = bare.lastIndexOf(':');
        return colon > 0 && bare.indexOf(']') < colon && PORT.matcher(bare.substring(colon + 1)).matches()
                ? bare.substring(0, colon) : bare;
    }

    private static IllegalArgumentException invalid(String format, Object... args) {
        return new IllegalArgumentException(format.formatted(args));
    }
}
