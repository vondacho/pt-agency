package ch.obya.pta.common.caller;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ch.obya.pta.common.caller.CallersConfig.Mode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CallersTest {

    static final String MAIN = "0123456789abcdef0123456789abcdef";
    static final CallerKeys KEYS = new CallerKeys(MAIN);

    record Rule(String path, List<String> methods, List<String> callers) implements CallersConfig.Only {
    }

    static Callers callers(Mode mode, String main) {
        return new Callers(new CallersConfig() {
            @Override public Mode mode() { return mode; }
            @Override public Optional<String> key() { return Optional.ofNullable(main); }
            @Override public String self() { return "pta-tenant"; }
            @Override public Optional<List<String>> allowed() { return Optional.of(List.of("site", "office", "console")); }
            @Override public Map<String, CallersConfig.Only> only() {
                return Map.of("writing", new Rule("/tenants", List.of("PUT", "DELETE"), List.of("office", "console")),
                        "fees", new Rule("/platform/fees", List.of("GET"), List.of("console", "accountant")),
                        "health", new Rule("/customers/*/health", List.of("GET"), List.of("site")));
            }
        });
    }

    static Optional<Callers.Refusal> asks(String caller, String key, String method, String path) {
        return callers(Mode.REFUSE, MAIN).refuses(caller, key, method, path);
    }

    static Optional<Callers.Refusal> asks(String caller, String method, String path) {
        return asks(caller, KEYS.of(caller), method, path);
    }

    /** The same as scripts/caller-key.sh gives: printf 'pta-admin-portal' | openssl dgst -sha256 -hmac "$MAIN" */
    @Test
    void a_key_is_the_one_the_script_gives() {
        assertThat(KEYS.of("pta-admin-portal")).isEqualTo("d5dec879d94a128e94aab2897bbbef9936efb044b6896abaafb0ae24acc30af8");
    }

    @Test
    void who_has_a_key_is_answered() {
        assertThat(asks("site", "GET", "/tenants/studio-nord")).isEmpty();
    }

    @Test
    void who_has_none_or_anothers_is_not_known() {
        assertThat(asks(null, null, "GET", "/tenants")).get().extracting(Callers.Refusal::known).isEqualTo(false);
        assertThat(asks("site", "", "GET", "/tenants")).get().extracting(Callers.Refusal::known).isEqualTo(false);
        assertThat(asks("console", KEYS.of("site"), "GET", "/tenants")).get().extracting(Callers.Refusal::known).isEqualTo(false);
        assertThat(asks("console", MAIN, "GET", "/tenants")).get().extracting(Callers.Refusal::known).isEqualTo(false);
    }

    @Test
    void who_has_nothing_to_do_here_is_refused() {
        assertThat(asks("stranger", "GET", "/tenants")).get().extracting(Callers.Refusal::known).isEqualTo(true);
    }

    @Test
    void only_some_may_do_some_things() {
        assertThat(asks("site", "PUT", "/tenants/studio-nord")).isPresent();
        assertThat(asks("office", "PUT", "/tenants/studio-nord")).isEmpty();
        assertThat(asks("office", "GET", "/platform/fees")).isPresent();
        // a rule's own callers need not be among the others
        assertThat(asks("accountant", "GET", "/platform/fees")).isEmpty();
        assertThat(asks("accountant", "GET", "/tenants")).isPresent();
        // whoever the client is
        assertThat(asks("site", "GET", "/customers/42/health/latest")).isEmpty();
        assertThat(asks("office", "GET", "/customers/42/health")).isPresent();
        assertThat(asks("office", "GET", "/customers/42")).isEmpty();
        // the start of the path, not of a word
        assertThat(asks("site", "PUT", "/tenants-seen")).isEmpty();
    }

    @Test
    void however_the_path_is_written() {
        for (var path : List.of("/tenants;a=b/studio-nord", "//tenants//studio-nord", "tenants/studio-nord", "/tenants/;/studio-nord")) {
            assertThat(asks("site", "PUT", path)).as(path).isPresent();
        }
    }

    @Test
    void nobody_is_asked_when_off() {
        var off = callers(Mode.OFF, null);
        assertThat(off.refuses(null, null, "GET", "/tenants")).isEmpty();
        assertThat(off.ownKey()).isEmpty();
    }

    @Test
    void a_service_without_the_main_key_does_not_start() {
        for (var mode : List.of(Mode.REFUSE, Mode.TELL)) {
            assertThatThrownBy(() -> callers(mode, null)).hasMessageContaining("PTA_CALLERS_KEY");
            assertThatThrownBy(() -> callers(mode, "short")).hasMessageContaining("PTA_CALLERS_KEY");
        }
    }
}
