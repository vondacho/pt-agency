package ch.obya.pta.common.tenant.edge;

import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.json.Json;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MembershipsTest {

    @Test
    void roles_per_business_from_the_organization_claim() {
        var claim = Json.createReader(new java.io.StringReader("""
                {"francois-marques": {"groups": ["/coach"]},
                 "luisa-castaneda": {"groups": ["/owner", "/staff", "/coach", "/admins"]},
                 "elsewhere": {}}""")).readObject();
        var memberships = Memberships.of(claim);
        assertEquals(Set.of("francois-marques", "luisa-castaneda", "elsewhere"), memberships.businesses());
        assertEquals(Set.of("coach"), memberships.roles("francois-marques"));
        // only the business roles
        assertEquals(Set.of("owner", "staff", "coach"), memberships.roles("luisa-castaneda"));
        assertEquals(Set.of(), memberships.roles("elsewhere"));
        assertEquals(Set.of(), memberships.roles("nowhere"));
        assertEquals(Set.of("francois-marques", "luisa-castaneda"), memberships.withRole("coach"));
        assertEquals(Set.of("luisa-castaneda"), memberships.withRole("staff"));
    }

    @Test
    void a_list_of_businesses_gives_membership_without_roles() {
        var memberships = Memberships.of(List.of("francois-marques"));
        assertTrue(memberships.member("francois-marques"));
        assertEquals(Set.of(), memberships.roles("francois-marques"));
        assertEquals(Set.of("coach"), Memberships.of(Map.of("a", Map.of("groups", List.of("/coach")))).roles("a"));
    }

    @Test
    void none_without_the_claim() {
        assertFalse(Memberships.of(null).member("francois-marques"));
        assertTrue(Memberships.of("not a claim").businesses().isEmpty());
    }
}
