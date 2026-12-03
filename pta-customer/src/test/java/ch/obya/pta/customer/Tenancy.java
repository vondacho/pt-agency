package ch.obya.pta.customer;

import static io.restassured.RestAssured.given;

import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;

/** Calls to pta-customer for one of the two seeded businesses. */
public final class Tenancy {

    public static final String FRANCOIS = "francois-marques";
    public static final String LUISA = "luisa-castaneda";

    private Tenancy() {
    }

    public static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant);
    }
}
