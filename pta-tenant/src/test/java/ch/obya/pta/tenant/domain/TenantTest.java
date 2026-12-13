package ch.obya.pta.tenant.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TenantTest {

    @Test
    void a_host_is_kept_in_lower_case_without_its_port() {
        assertEquals("office.example.ch", Tenant.host(" Office.Example.CH:8085 "));
        assertEquals("localhost", Tenant.host("localhost:8081"));
        assertEquals("office.example.ch", Tenant.host("office.example.ch"));
    }

    @Test
    void only_a_port_is_dropped_after_a_colon() {
        assertEquals("www:move.example.ch", Tenant.host("www:move.example.ch"));
        assertEquals("move.example.ch:", Tenant.host("move.example.ch:"));
        assertThrows(IllegalArgumentException.class, () -> new Tenant.Host("www:move.example.ch", Tenant.Portal.WWW));
        assertEquals("move.example.ch", new Tenant.Host("move.example.ch:443", Tenant.Portal.WWW).host());
    }
}
