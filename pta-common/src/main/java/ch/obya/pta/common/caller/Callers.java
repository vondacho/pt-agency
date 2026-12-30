package ch.obya.pta.common.caller;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import io.quarkus.runtime.StartupEvent;

import ch.obya.pta.common.caller.CallersConfig.Mode;

/** Who calls this service, and whether they may. */
@ApplicationScoped
public class Callers {

    /** Why a call is refused; {@code known}: the caller is who they say, but this is not for them. */
    public record Refusal(boolean known, String reason) {
    }

    private final CallersConfig config;
    private final CallerKeys keys;

    @Inject
    public Callers(CallersConfig config) {
        this.config = config;
        this.keys = config.mode() == Mode.OFF ? null : new CallerKeys(config.key().orElse(null));
    }

    /** A service that could not tell its callers apart does not start. */
    void check(@Observes StartupEvent started) {
        if (config.mode() != Mode.OFF && config.allowed().orElse(List.of()).isEmpty()) {
            throw new IllegalStateException("pta.callers.allowed names nobody: this service would answer no one");
        }
    }

    public Mode mode() {
        return config.mode();
    }

    /** This service's own name and key, for the services it calls; none when nobody is asked. */
    public Optional<String> ownKey() {
        return Optional.ofNullable(keys).map(k -> k.of(self()));
    }

    public String self() {
        return config.self();
    }

    /** @param asked the path, as the caller wrote it: "/tenants;x/a" and "//tenants/a" lead where "/tenants/a" does */
    public Optional<Refusal> refuses(String caller, String key, String method, String asked) {
        if (keys == null) return Optional.empty();
        if (caller == null || caller.isBlank() || key == null || key.isBlank()) return refusal(false, "no caller's key");
        if (!keys.isOf(caller, key)) return refusal(false, "not the key of the caller named");
        var path = plain(asked);
        var only = config.only().values().stream()
                .filter(rule -> isUnder(path, rule.path()) && rule.methods().contains(method)).toList();
        var allowed = only.isEmpty()
                ? config.allowed().orElse(List.of()).contains(caller)
                : only.stream().allMatch(rule -> rule.callers().contains(caller));
        return allowed ? Optional.empty() : refusal(true, "not for this caller");
    }

    static String plain(String path) {
        return ("/" + path).replaceAll(";[^/]*", "").replaceAll("/{2,}", "/");
    }

    /** Whole parts of a path only; "*" stands for any one. */
    private static boolean isUnder(String path, String start) {
        var asked = path.split("/");
        var parts = start.split("/");
        return asked.length >= parts.length
                && IntStream.range(0, parts.length).allMatch(i -> parts[i].equals("*") || parts[i].equals(asked[i]));
    }

    private static Optional<Refusal> refusal(boolean known, String reason) {
        return Optional.of(new Refusal(known, reason));
    }
}
