package ch.obya.pta.tenant.infrastructure.data;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Tenant;

/**
 * A tenant read from an instance folder ({@code instances/<slug>/}): its {@code application.properties}
 * ({@code pta.tenant}, {@code pta.tenant.offerings}, {@code pta.tenant.hosts}, {@code pta.brand.*}) and the files of
 * its {@code brand/} folder.
 */
final class InstanceImporter {

    /** What an instance folder holds. */
    record Instance(Tenant tenant, Map<String, byte[]> assets) {
    }

    private InstanceImporter() {
    }

    /** The instance folders under {@code root}: those holding an application.properties. */
    static List<Path> folders(Path root) throws IOException {
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> children = Files.list(root)) {
            return children.filter(dir -> Files.isRegularFile(dir.resolve("application.properties"))).sorted().toList();
        }
    }

    /** @param extraHosts hosts added to the instance's own, by slug (e.g. {@code <slug>.localhost} in development) */
    static Instance read(Path folder, java.util.function.Function<String, List<Tenant.Host>> extraHosts) throws IOException {
        var p = new Properties();
        try (Reader in = Files.newBufferedReader(folder.resolve("application.properties"), StandardCharsets.UTF_8)) {
            p.load(in);
        }
        var id = p.getProperty("pta.tenant", folder.getFileName().toString()).strip();
        var hosts = new ArrayList<Tenant.Host>();
        for (var entry : list(p, "pta.tenant.hosts")) {
            // portal:host, e.g. www:francois.example
            var parts = entry.split(":", 2);
            if (parts.length != 2) throw new IllegalArgumentException("pta.tenant.hosts: %s is not portal:host".formatted(entry));
            hosts.add(new Tenant.Host(parts[1], Tenant.Portal.valueOf(parts[0].strip().toUpperCase(java.util.Locale.ROOT))));
        }
        hosts.addAll(extraHosts.apply(id));
        var offerings = EnumSet.noneOf(Tenant.Offering.class);
        list(p, "pta.tenant.offerings").forEach(o -> offerings.add(Tenant.Offering.valueOf(o.toUpperCase(java.util.Locale.ROOT))));
        var brand = new Tenant.Brand(
                byLanguage(p, "pta.brand.tagline."),
                byLanguage(p, "pta.brand.subline."),
                blankToNull(p.getProperty("pta.brand.default-language")),
                list(p, "pta.brand.languages"),
                new Tenant.Contact(blankToNull(p.getProperty("pta.brand.contact.place")),
                        blankToNull(p.getProperty("pta.brand.contact.address")),
                        blankToNull(p.getProperty("pta.brand.contact.email")),
                        blankToNull(p.getProperty("pta.brand.contact.phone"))),
                links(p),
                p.getProperty("pta.brand.banner-seconds") == null ? null : Integer.valueOf(p.getProperty("pta.brand.banner-seconds").strip()),
                list(p, "pta.brand.banner-positions"));
        var tenant = new Tenant(id, p.getProperty("pta.brand.name", id), Tenant.Status.ACTIVE,
                p.getProperty("pta.brand.currency"), hosts, offerings, brand, false);
        return new Instance(tenant, assets(folder.resolve("brand")));
    }

    private static Map<String, byte[]> assets(Path dir) throws IOException {
        var assets = new TreeMap<String, byte[]>();
        if (!Files.isDirectory(dir)) return assets;
        try (Stream<Path> files = Files.list(dir)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                var name = file.getFileName().toString();
                if (Asset.typeOf(name).isPresent()) assets.put(name, Files.readAllBytes(file));
            }
        }
        return assets;
    }

    private static List<String> list(Properties p, String key) {
        var value = p.getProperty(key);
        return value == null || value.isBlank() ? List.of()
                : Arrays.stream(value.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    private static Map<String, String> byLanguage(Properties p, String prefix) {
        var map = new TreeMap<String, String>();
        p.stringPropertyNames().stream().filter(k -> k.startsWith(prefix))
                .forEach(k -> map.put(k.substring(prefix.length()), p.getProperty(k)));
        return map;
    }

    /** Footer links, in their label's order (as the sites showed them). */
    private static Map<String, String> links(Properties p) {
        var map = new LinkedHashMap<String, String>();
        new TreeMap<>(byLanguage(p, "pta.brand.links.")).forEach(map::put);
        return map;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
