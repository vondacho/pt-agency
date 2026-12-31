package ch.obya.pta.acceptance;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/**
 * The registry as it is deployed: a business registered, found by its address, with its words and pictures; a demo one removed.
 */
@QuarkusIntegrationTest
@TestProfile(AsDeployed.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TenantIT {

    DevServicesContext services;

    private static final String STUDIO = "studio-nord";

    private static RequestSpecification platform() {
        return AsDeployed.calledBy("pta-admin-portal").contentType("application/json");
    }

    private static byte[] picture(int width, int height) throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }

    private static byte[] file(String name) {
        return platform().get("/tenants/{id}/assets/{name}", STUDIO, name).then().statusCode(200).extract().asByteArray();
    }

    private static void add(String name, byte[] bytes) {
        platform().contentType("application/octet-stream").body(bytes).put("/tenants/{id}/assets/{name}", STUDIO, name).then().statusCode(200);
    }

    @Test
    @Order(1)
    void a_business_is_registered_and_found_by_its_address() {
        platform().body(Map.of("name", "Studio Nord", "currency", "eur",
                "hosts", List.of(Map.of("host", "nord.example", "portal", "WWW")),
                "brand", Map.of("languages", List.of("de", "en"), "tagline", Map.of("de", "Tanzt!"))))
                .put("/tenants/{id}", STUDIO).then().statusCode(201);

        var read = platform().get("/tenants/{id}", STUDIO).then().statusCode(200).extract().jsonPath();
        assertThat(read.getString("currency")).isEqualTo("EUR");
        assertThat(read.getString("brand.tagline.de")).isEqualTo("Tanzt!");
        platform().queryParam("portal", "WWW").get("/tenants/by-host/{host}", "nord.example").then().statusCode(200).body("id", equalTo(STUDIO));

        Map<String, Object> changed = read.getMap("");
        changed.put("status", "SUSPENDED");
        platform().body(changed).put("/tenants/{id}", STUDIO).then().statusCode(200);
        platform().get("/tenants").then().statusCode(200).body("status", contains("SUSPENDED"));
    }

    @Test
    @Order(2)
    void its_pictures_and_texts_are_kept_as_they_came() throws IOException {
        var logo = picture(40, 20);
        add("logo.png", logo);
        assertThat(file("logo.png")).isEqualTo(logo);
        platform().get("/tenants/{id}/assets", STUDIO).then().statusCode(200).body("name", contains("logo.png"))
                .body("[0].width", equalTo(40)).body("[0].height", equalTo(20));

        platform().contentType("application/octet-stream").body("not a picture".getBytes())
                .put("/tenants/{id}/assets/{name}", STUDIO, "banner.png").then().statusCode(400);
        platform().delete("/tenants/{id}/assets/{name}", STUDIO, "logo.png").then().statusCode(204);
        platform().get("/tenants/{id}/assets/{name}", STUDIO, "logo.png").then().statusCode(404);
    }

    @Test
    @Order(3)
    void only_a_demo_business_is_removed_and_by_the_platform_only() {
        platform().body(Map.of("name", "Demo", "demo", true)).put("/tenants/{id}", "demo-studio").then().statusCode(201);
        AsDeployed.calledBy("pta-customers-portal").delete("/tenants/{id}", "demo-studio").then().statusCode(403);
        platform().delete("/tenants/{id}", "demo-studio").then().statusCode(204);
        platform().get("/tenants/{id}", "demo-studio").then().statusCode(404);
        platform().delete("/tenants/{id}", STUDIO).then().statusCode(409);
    }

    /** Last: what the others wrote. */
    @Test
    @Order(Integer.MAX_VALUE)
    void every_kind_of_thing_kept_was_written() {
        AsDeployed.everyTableWasWritten(services);
    }
}
