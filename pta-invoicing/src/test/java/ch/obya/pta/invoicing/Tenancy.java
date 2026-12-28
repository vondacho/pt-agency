package ch.obya.pta.invoicing;

import static io.restassured.RestAssured.given;

import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;

/** Calls to pta-invoicing for one of the two seeded businesses. */
public final class Tenancy {

    public static final String FABIEN = "fabien-gerard";
    public static final String LUCIA = "lucia-nunez";

    private Tenancy() {
    }

    public static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant);
    }
}
