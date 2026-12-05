package ch.obya.pta.backoffice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/** The header's brand files, as on the business's sign-in pages: its own, from pta-tenant (francois-marques in the tests). */
@QuarkusTest
@ConnectWireMock
@TestSecurity(user = "someone")
class BrandFilesTest {

    WireMock wiremock;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques")).willReturn(okJson("""
                {"id":"francois-marques","name":"Someone","currency":"CHF"}""")));
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques/assets")).willReturn(okJson("""
                [{"name":"logo.png","contentType":"image/png","size":3},{"name":"banner-1.jpg","contentType":"image/jpeg","size":3},
                 {"name":"theme.css","contentType":"text/css","size":10}]""")));
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques/assets/logo.png")).willReturn(aResponse().withBody(new byte[]{1, 2, 3})));
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques/assets/banner-1.jpg")).willReturn(aResponse().withBody(new byte[]{4, 5, 6})));
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques/assets/theme.css")).willReturn(aResponse().withBody(":root { }")));
    }

    @Test
    void serves_the_business_s_logo_picture_and_colours() {
        given().when().get("/brand/logo").then().statusCode(200).contentType("image/png");
        given().when().get("/brand/banner").then().statusCode(200).contentType("image/jpeg");
        given().when().get("/brand/theme.css").then().statusCode(200).contentType("text/css").body(equalTo(":root { }"));
    }

    @Test
    void nothing_else() {
        given().when().get("/brand/favicon.png").then().statusCode(404);
        // a business without a logo: its initials
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques/assets")).willReturn(okJson("[]")));
        given().when().get("/brand/logo").then().statusCode(404);
    }
}
