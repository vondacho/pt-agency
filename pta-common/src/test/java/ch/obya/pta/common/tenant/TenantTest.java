package ch.obya.pta.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class TenantTest {

    @ParameterizedTest
    @ValueSource(strings = {"fabien-gerard", "lucia-nunez", "a", "studio9"})
    void a_slug_names_a_tenant(String slug) {
        assertThat(TenantId.of(slug).value()).isEqualTo(slug);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Fabien", "-studio", "studio-", "a b", "Studio", "x/../y"})
    void anything_else_does_not(String value) {
        assertThatThrownBy(() -> TenantId.of(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_context_without_tenant_refuses_to_answer() {
        var context = new TenantContext();
        assertThat(context.find()).isEmpty();
        assertThatThrownBy(context::current).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void a_context_keeps_its_tenant() {
        var context = new TenantContext();
        context.set(TenantId.of("fabien-gerard"));
        context.set(TenantId.of("fabien-gerard"));
        assertThat(context.current()).isEqualTo(TenantId.of("fabien-gerard"));
        assertThatThrownBy(() -> context.set(TenantId.of("lucia-nunez"))).isInstanceOf(IllegalStateException.class);
    }
}
