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
                Files.writeString(dir.resolve("banner-1.svg"), "<svg xmlns='http://www.w3.org/2000/svg'/>");
                var picture = new java.awt.image.BufferedImage(40, 30, java.awt.image.BufferedImage.TYPE_INT_RGB);
                javax.imageio.ImageIO.write(picture, "png", dir.resolve("banner-2.png").toFile());
                Files.writeString(dir.resolve("theme.css"), ":root { --accent: #c2410c; }");
                Files.writeString(dir.resolve("messages.json"), "{\"pt\": {\"home\": {\"title\": \"Treine comigo\"}}}");
                return dir;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.ofEntries(
                    Map.entry("pta.brand.name", "François Marques"),
                    Map.entry("pta.brand.default-language", "pt"),
                    Map.entry("pta.brand.currency", "eur"),
                    Map.entry("pta.brand.languages", "pt,fr,de,en"),
                    Map.entry("pta.brand.tagline.pt", "Invista na sua saúde"),
                    Map.entry("pta.brand.contact.place", "François Marques, personal trainer"),
                    Map.entry("pta.brand.contact.email", "contact@example.test"),
                    Map.entry("pta.brand.links.Instagram", "https://www.instagram.com/example"),
                    Map.entry("pta.brand.assets-dir", ASSETS.toString()),
                    Map.entry("pta.brand.banner-seconds", "8"),
                    Map.entry("pta.brand.banner-positions", "60% 25%"));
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
                        "banner", equalTo("/brand/banner-1.svg"),
                        "banners.url", contains("/brand/banner-1.svg", "/brand/banner-2.png"),
                        "banners[0].width", org.hamcrest.Matchers.nullValue(),
                        "banners[1].width", equalTo(40), "banners[1].height", equalTo(30),
                        "banners[0].position", equalTo("60% 25%"),
                        "banners[1].position", org.hamcrest.Matchers.nullValue(),
                        "bannerSeconds", equalTo(8),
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
