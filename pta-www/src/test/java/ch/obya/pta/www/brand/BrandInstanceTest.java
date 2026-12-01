package ch.obya.pta.www.brand;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/** Another coach's instance: own name, texts, languages and assets, the defaults for what it lacks. */
@QuarkusTest
@TestProfile(BrandInstanceTest.Instance.class)
class BrandInstanceTest {

    public static class Instance implements QuarkusTestProfile {
        static final Path ASSETS = assets();

        private static Path assets() {
            try {
                var dir = Files.createTempDirectory("brand");
                Files.writeString(dir.resolve("logo.svg"), "<svg xmlns='http://www.w3.org/2000/svg'/>");
                Files.writeString(dir.resolve("theme.css"), ":root { --accent: #c2410c; }");
                Files.writeString(dir.resolve("messages.json"), "{\"pt\": {\"home\": {\"title\": \"Treine comigo\"}}}");
                return dir;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "pta.brand.name", "François Marques",
                    "pta.brand.default-language", "pt",
                    "pta.brand.currency", "eur",
                    "pta.brand.languages", "pt,fr,de,en",
                    "pta.brand.tagline.pt", "Invista na sua saúde",
                    "pta.brand.contact.place", "François Marques, personal trainer",
                    "pta.brand.contact.email", "contact@example.test",
                    "pta.brand.links.Instagram", "https://www.instagram.com/example",
                    "pta.brand.assets-dir", ASSETS.toString());
        }
    }

    @Test
    void the_instance_brand_is_served() {
        given().when().get("/api/brand").then().statusCode(200)
                .body("name", equalTo("François Marques"),
                        "defaultLanguage", equalTo("pt"),
                        "currency", equalTo("EUR"),
                        "languages", contains("pt", "fr", "de", "en"),
                        "tagline.pt", equalTo("Invista na sua saúde"),
                        "contact.email", equalTo("contact@example.test"),
                        "links[0].label", equalTo("Instagram"),
                        "logo", equalTo("/brand/logo.svg"),
                        "banner", equalTo("/brand/banner.svg"),
                        "messages", equalTo("/brand/messages.json"));
    }

    @Test
    void its_assets_override_the_defaults() {
        given().when().get("/brand/theme.css").then().statusCode(200).body(equalTo(":root { --accent: #c2410c; }"));
        given().when().get("/brand/logo.svg").then().statusCode(200);
        given().when().get("/brand/favicon.ico").then().statusCode(200);
        given().when().get("/brand/messages.json").then().statusCode(200)
                .contentType("application/json").body("pt.home.title", equalTo("Treine comigo"));
    }
}
