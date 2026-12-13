package ch.obya.pta.tenant;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.tenant.infrastructure.web.TenantResource;

/** The registry, read from the repository's instance folders at start (instances/). */
@TestHTTPEndpoint(TenantResource.class)
@QuarkusTest
class TenantResourceTest {

    @Test
    void the_instance_folders_are_the_registered_businesses() {
        given().when().get().then().statusCode(200)
                .body("id", hasItems("francois-marques", "luisa-castaneda"));
        given().when().get("/francois-marques").then().statusCode(200)
                .body("name", equalTo("François Marques"),
                        "currency", equalTo("EUR"),
                        "offerings", containsInAnyOrder("APPOINTMENTS", "GROUP_CLASSES", "PASSES"),
                        "brand.defaultLanguage", equalTo("pt"),
                        "brand.languages", equalTo(java.util.List.of("pt", "fr", "de", "en")),
                        "brand.tagline.pt", equalTo("Invista na sua saúde."),
                        "brand.bannerPositions.size()", equalTo(7),
                        // left empty in the instance: no address
                        "brand.contact.address", nullValue());
        given().when().get("/luisa-castaneda").then().statusCode(200)
                .body("name", equalTo("Luisa Castañeda"), "currency", equalTo("CHF"),
                        "offerings", containsInAnyOrder("GROUP_CLASSES", "PASSES"),
                        "brand.links.LinkedIn", containsString("linkedin.com"));
    }

    @Test
    void a_portal_finds_its_business_by_host_whatever_the_port() {
        given().when().get("/by-host/{host}", "luisa-castaneda.localhost:8081").then().statusCode(200)
                .body("id", equalTo("luisa-castaneda"));
        given().queryParam("portal", "WORKSPACE").when().get("/by-host/{host}", "FRANCOIS-MARQUES.localhost").then().statusCode(200)
                .body("id", equalTo("francois-marques"));
        // the first instance answers at localhost
        given().queryParam("portal", "BACKOFFICE").when().get("/by-host/{host}", "localhost:8085").then().statusCode(200)
                .body("id", equalTo("francois-marques"));
        given().when().get("/by-host/{host}", "unknown.example").then().statusCode(404);
    }

    @Test
    void a_business_is_registered_and_changed() {
        var body = """
                {"name":"Studio Nord","currency":"eur","offerings":["GROUP_CLASSES"],
                 "hosts":[{"host":"studio-nord.example","portal":"WWW"},{"host":"office.studio-nord.example","portal":"BACKOFFICE"}],
                 "brand":{"languages":["de","en"],"tagline":{"de":"Beweg dich"}}}""";
        given().contentType("application/json").body(body).when().put("/studio-nord")
                .then().statusCode(201).body("currency", equalTo("EUR"), "brand.defaultLanguage", equalTo("de"),
                        "status", equalTo("ACTIVE"), "brand.bannerSeconds", equalTo(6));
        given().contentType("application/json").body(body.replace("Studio Nord", "Studio Nord GmbH")).when().put("/studio-nord")
                .then().statusCode(200).body("name", equalTo("Studio Nord GmbH"));
        given().queryParam("portal", "BACKOFFICE").when().get("/by-host/{host}", "office.studio-nord.example")
                .then().statusCode(200).body("id", equalTo("studio-nord"));
        // a host serves its portal for one business only, but the same host may serve another portal
        given().contentType("application/json").body("""
                {"name":"Copycat","hosts":[{"host":"studio-nord.example","portal":"WWW"}]}""")
                .when().put("/copycat").then().statusCode(409).contentType("application/problem+json");
        given().when().get("/copycat").then().statusCode(404);
    }

    @Test
    void an_invalid_business_is_refused() {
        given().contentType("application/json").body("{\"name\":\"X\"}").when().put("/Not A Slug").then().statusCode(400);
        given().contentType("application/json").body("{\"name\":\"X\",\"brand\":{\"languages\":[\"it\"]}}")
                .when().put("/x-studio").then().statusCode(400).body("detail", containsString("it"));
        given().contentType("application/json").body("{\"name\":\"X\",\"currency\":\"euro\"}")
                .when().put("/x-studio").then().statusCode(400);
        given().contentType("application/json").body("{\"id\":\"other\",\"name\":\"X\"}")
                .when().put("/x-studio").then().statusCode(400);
        // a portal and a host in one (the instance folders' notation): refused, not cut down to "www"
        given().contentType("application/json")
                .body("{\"name\":\"X\",\"hosts\":[{\"host\":\"www:x-studio.example\",\"portal\":\"WWW\"}]}")
                .when().put("/x-studio").then().statusCode(400).body("detail", containsString("www:x-studio.example"));
    }

    @Test
    void brand_files_come_from_the_instance_folder_with_the_size_of_pictures() {
        given().when().get("/francois-marques/assets").then().statusCode(200)
                .body("name", hasItems("logo.svg", "favicon.png", "theme.css", "messages.json", "banner-1.jpg", "banner-7.jpg"),
                        "find { it.name == 'banner-1.jpg' }.width", notNullValue(),
                        "find { it.name == 'logo.svg' }.width", nullValue());
        given().when().get("/luisa-castaneda/assets").then().statusCode(200)
                .body("name", hasItems("logo.png", "banner.jpg"), "name", not(hasItem("logo.svg")));
        given().when().get("/francois-marques/assets/theme.css").then().statusCode(200)
                .contentType(containsString("text/css")).header("X-Content-Type-Options", "nosniff");
    }

    @Test
    void a_brand_file_is_stored_replaced_and_removed() {
        given().contentType("text/css").body(":root { --accent: #123456; }").when().put("/luisa-castaneda/assets/extra.css")
                .then().statusCode(200).body("contentType", containsString("text/css"), "size", equalTo(28));
        given().when().get("/luisa-castaneda/assets/extra.css").then().statusCode(200)
                .body(equalTo(":root { --accent: #123456; }"));
        given().when().delete("/luisa-castaneda/assets/extra.css").then().statusCode(204);
        given().when().get("/luisa-castaneda/assets/extra.css").then().statusCode(404);

        given().contentType("text/plain").body("x").when().put("/luisa-castaneda/assets/script.js").then().statusCode(400);
        given().contentType("text/css").body("x").when().put("/nobody/assets/theme.css").then().statusCode(404);
    }
}
