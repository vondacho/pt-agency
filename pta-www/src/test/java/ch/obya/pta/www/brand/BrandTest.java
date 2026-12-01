package ch.obya.pta.www.brand;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;

/** The built-in brand: PT Agency, its defaults assets. */
@QuarkusTest
class BrandTest {

    @Test
    void the_brand_is_public_with_the_default_assets() {
        given().when().get("/api/brand").then().statusCode(200)
                .body("name", equalTo("PT Agency"),
                        "currency", equalTo("CHF"),
                        "defaultLanguage", equalTo("en"),
                        "languages", contains("fr", "en", "es", "pt", "de"),
                        "contact.place", equalTo("PT Agency studio"),
                        "contact.address", equalTo("Rue du Lac 12\n1003 Lausanne"),
                        "logo", nullValue(),
                        "banner", equalTo("/brand/banner.svg"),
                        "banners.url", contains("/brand/banner.svg"),
                        "bannerSeconds", equalTo(6),
                        "favicon", equalTo("/brand/favicon.ico"),
                        "messages", nullValue());
    }

    @Test
    void the_default_assets_are_served() {
        given().when().get("/brand/banner.svg").then().statusCode(200)
                .header("Content-Type", startsWith("image/svg+xml"))
                .header("X-Content-Type-Options", "nosniff");
        given().when().get("/brand/theme.css").then().statusCode(200).header("Content-Type", startsWith("text/css"));
    }

    @Test
    void only_known_asset_files_are_served() {
        given().when().get("/brand/logo.png").then().statusCode(404);
        given().when().get("/brand/application.properties").then().statusCode(404);
        given().when().get("/brand/..%2Fapplication.properties").then().statusCode(404);
        given().when().get("/brand/.hidden.css").then().statusCode(404);
    }
}
