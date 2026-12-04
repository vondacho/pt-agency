package ch.obya.pta.console;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/**
 * The operator's console against stubs of pta-tenant, pta-invoicing and Keycloak (its token and admin API at
 * /realms/pta and /admin/realms/pta).
 */
@QuarkusTest
@ConnectWireMock
class ConsoleTest {

    static final String ADMIN = "/admin/realms/pta";
    static final String FRANCOIS = """
            {"id":"francois-marques","name":"François Marques","status":"ACTIVE","currency":"EUR",
             "hosts":[{"host":"francois-marques.localhost","portal":"WWW"}],"offerings":["APPOINTMENTS","PASSES"],
             "brand":{"defaultLanguage":"pt","languages":["pt","en"]}}""";

    WireMock wiremock;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        wiremock.resetScenarios();
        wiremock.register(post(urlPathEqualTo("/realms/pta/protocol/openid-connect/token"))
                .willReturn(okJson("{\"access_token\":\"t\"}")));
    }

    private static String json(Object... keyValues) {
        var s = new StringBuilder("{");
        for (int i = 0; i < keyValues.length; i += 2) {
            if (i > 0) s.append(',');
            s.append('"').append(keyValues[i]).append("\":\"").append(keyValues[i + 1]).append('"');
        }
        return s.append('}').toString();
    }

    @Test
    void only_the_platform_s_operator_gets_in() {
        given().when().get("/api/me").then().statusCode(401);
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void a_business_s_staff_is_no_operator() {
        given().when().get("/api/me").then().statusCode(200).body("operator", equalTo(false));
        given().when().get("/api/businesses").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void the_businesses_with_whether_their_sign_in_exists() {
        wiremock.register(get(urlPathEqualTo("/tenants")).willReturn(okJson("[" + FRANCOIS
                + ",{\"id\":\"luisa-castaneda\",\"name\":\"Luisa Castañeda\",\"currency\":\"CHF\"}]")));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations"))
                .willReturn(okJson("[" + json("id", "o1", "name", "François Marques", "alias", "francois-marques") + "]")));
        given().when().get("/api/businesses").then().statusCode(200)
                .body("id", contains("francois-marques", "luisa-castaneda"), "signIn", contains(true, false),
                        "[0].offerings", contains("APPOINTMENTS", "PASSES"), "[1].status", equalTo("ACTIVE"));
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void a_new_business_is_registered_and_gets_its_sign_in() {
        wiremock.register(get(urlPathEqualTo("/tenants/studio-nord")).inScenario("new").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(notFound()));
        wiremock.register(put(urlPathEqualTo("/tenants/studio-nord")).inScenario("new").willSetStateTo("registered")
                .willReturn(okJson("""
                        {"id":"studio-nord","name":"Studio Nord","status":"ACTIVE","currency":"CHF",
                         "hosts":[{"host":"studio-nord.ch","portal":"WWW"},{"host":"office.studio-nord.ch","portal":"BACKOFFICE"}]}""")));
        wiremock.register(get(urlPathEqualTo("/tenants/studio-nord")).inScenario("new").whenScenarioStateIs("registered")
                .willReturn(okJson("{\"id\":\"studio-nord\",\"name\":\"Studio Nord\",\"currency\":\"CHF\"}")));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations")).inScenario("org").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(okJson("[]")));
        wiremock.register(post(urlPathEqualTo(ADMIN + "/organizations")).inScenario("org").willSetStateTo("created")
                .willReturn(aResponse().withStatus(201).withHeader("Location", "http://kc" + ADMIN + "/organizations/o9")));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations")).inScenario("org").whenScenarioStateIs("created")
                .willReturn(okJson("[" + json("id", "o9", "name", "Studio Nord", "alias", "studio-nord") + "]")));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations/o9/groups")).willReturn(okJson("[]")));
        wiremock.register(post(urlPathEqualTo(ADMIN + "/organizations/o9/groups")).willReturn(aResponse().withStatus(201)));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations/o9/members")).willReturn(okJson("[]")));

        given().header("X-PTA-Request", "1").contentType("application/json").body("""
                        {"name":"Studio Nord","currency":"chf","offerings":["GROUP_CLASSES"],
                         "hosts":[{"host":"studio-nord.ch","portal":"WWW"},{"host":"office.studio-nord.ch","portal":"BACKOFFICE"}]}""")
                .when().put("/api/businesses/studio-nord").then().statusCode(200)
                .body("id", equalTo("studio-nord"), "signIn", equalTo(true));

        wiremock.verifyThat(putRequestedFor(urlPathEqualTo("/tenants/studio-nord")).withRequestBody(equalToJson("""
                {"id":"studio-nord","name":"Studio Nord","currency":"CHF","offerings":["GROUP_CLASSES"],
                 "hosts":[{"host":"studio-nord.ch","portal":"WWW"},{"host":"office.studio-nord.ch","portal":"BACKOFFICE"}]}""")));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo(ADMIN + "/organizations")).withRequestBody(equalToJson("""
                {"name":"Studio Nord","alias":"studio-nord","enabled":true,"description":"The business studio-nord",
                 "domains":[{"name":"studio-nord.ch"},{"name":"office.studio-nord.ch"}],
                 "attributes":{"ptaSite":["https://studio-nord.ch"]}}""")));
        for (var role : new String[]{"owner", "staff", "coach"}) {
            wiremock.verifyThat(postRequestedFor(urlPathEqualTo(ADMIN + "/organizations/o9/groups"))
                    .withRequestBody(matchingJsonPath("$.name", WireMock.equalTo(role))));
        }
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void a_change_keeps_the_brand_the_console_does_not_edit() {
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques")).willReturn(okJson(FRANCOIS)));
        wiremock.register(put(urlPathEqualTo("/tenants/francois-marques")).willReturn(okJson(FRANCOIS)));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations"))
                .willReturn(okJson("[{\"id\":\"o1\",\"name\":\"François Marques\",\"alias\":\"francois-marques\",\"domains\":[{\"name\":\"francois-marques.localhost\"}],\"attributes\":{\"ptaSite\":[\"https://francois-marques.localhost\"],\"ptaLanguages\":[\"pt\",\"en\"]}}]")));
        wiremock.register(get(urlPathMatching(ADMIN + "/organizations/o1/(groups|members)")).willReturn(okJson("[]")));
        wiremock.register(post(urlPathEqualTo(ADMIN + "/organizations/o1/groups")).willReturn(aResponse().withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"name\":\"François Marques\",\"status\":\"SUSPENDED\"}")
                .when().put("/api/businesses/francois-marques").then().statusCode(200);
        wiremock.verifyThat(putRequestedFor(urlPathEqualTo("/tenants/francois-marques"))
                .withRequestBody(matchingJsonPath("$.status", WireMock.equalTo("SUSPENDED")))
                .withRequestBody(matchingJsonPath("$.brand.defaultLanguage", WireMock.equalTo("pt"))));
        // the organization was up to date: not changed
        wiremock.verifyThat(0, putRequestedFor(urlPathEqualTo(ADMIN + "/organizations/o1")));
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void the_languages_of_a_business_s_portals_go_to_its_brand() {
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques")).willReturn(okJson(FRANCOIS)));
        wiremock.register(put(urlPathEqualTo("/tenants/francois-marques")).willReturn(okJson(FRANCOIS)));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations"))
                .willReturn(okJson("[{\"id\":\"o1\",\"name\":\"François Marques\",\"alias\":\"francois-marques\",\"domains\":[{\"name\":\"francois-marques.localhost\"}],\"attributes\":{\"ptaSite\":[\"https://francois-marques.localhost\"],\"ptaLanguages\":[\"pt\",\"en\"]}}]")));
        wiremock.register(get(urlPathMatching(ADMIN + "/organizations/o1/(groups|members)")).willReturn(okJson("[]")));
        wiremock.register(post(urlPathEqualTo(ADMIN + "/organizations/o1/groups")).willReturn(aResponse().withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"name\":\"François Marques\",\"languages\":[\"pt\",\"en\"],\"defaultLanguage\":\"pt\"}")
                .when().put("/api/businesses/francois-marques").then().statusCode(200);
        wiremock.verifyThat(putRequestedFor(urlPathEqualTo("/tenants/francois-marques"))
                .withRequestBody(equalToJson("{\"brand\":{\"languages\":[\"pt\",\"en\"],\"defaultLanguage\":\"pt\"}}", true, true)));
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"name\":\"François Marques\",\"languages\":[\"pt\",\"it\"]}")
                .when().put("/api/businesses/francois-marques").then().statusCode(400);
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"name\":\"François Marques\",\"languages\":[\"pt\"],\"defaultLanguage\":\"fr\"}")
                .when().put("/api/businesses/francois-marques").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void the_console_tells_its_languages() {
        given().when().get("/api/me").then().statusCode(200)
                .body("operator", equalTo(true), "languages", contains("fr", "en", "de", "es", "pt"), "defaultLanguage", equalTo("en"));
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void someone_new_gets_an_account_an_invitation_and_their_roles() {
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques")).willReturn(okJson(FRANCOIS)));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations"))
                .willReturn(okJson("[{\"id\":\"o1\",\"name\":\"François Marques\",\"alias\":\"francois-marques\",\"domains\":[{\"name\":\"francois-marques.localhost\"}],\"attributes\":{\"ptaSite\":[\"https://francois-marques.localhost\"],\"ptaLanguages\":[\"pt\",\"en\"]}}]")));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations/o1/groups")).willReturn(okJson("""
                [{"id":"g1","name":"owner"},{"id":"g2","name":"staff"},{"id":"g3","name":"coach"}]""")));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/users")).willReturn(okJson("[]")));
        wiremock.register(post(urlPathEqualTo(ADMIN + "/users"))
                .willReturn(aResponse().withStatus(201).withHeader("Location", "http://kc" + ADMIN + "/users/u7")));
        wiremock.register(put(urlPathEqualTo(ADMIN + "/users/u7/execute-actions-email")).willReturn(aResponse().withStatus(204)));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations/o1/members")).inScenario("m").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(okJson("[]")));
        wiremock.register(post(urlPathEqualTo(ADMIN + "/organizations/o1/members")).inScenario("m").willSetStateTo("member")
                .willReturn(aResponse().withStatus(201)));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations/o1/members")).inScenario("m").whenScenarioStateIs("member")
                .willReturn(okJson("[{\"id\":\"u7\",\"email\":\"nina@example.ch\",\"firstName\":\"Nina\",\"emailVerified\":false}]")));
        wiremock.register(put(urlPathMatching(ADMIN + "/organizations/o1/groups/g./members/u7")).willReturn(aResponse().withStatus(204)));
        wiremock.register(delete(urlPathMatching(ADMIN + "/organizations/o1/groups/g./members/u7")).willReturn(notFound()));
        wiremock.register(get(urlPathEqualTo(ADMIN + "/organizations/o1/groups/g3/members")).willReturn(okJson("[{\"id\":\"u7\"}]")));
        wiremock.register(get(urlPathMatching(ADMIN + "/organizations/o1/groups/g[12]/members")).willReturn(okJson("[]")));

        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"email\":\"Nina@Example.ch\",\"firstName\":\"Nina\",\"lastName\":\"Keller\",\"roles\":[\"coach\"]}")
                .when().put("/api/businesses/francois-marques/people").then().statusCode(200)
                .body("people.email", contains("nina@example.ch"), "people[0].roles", contains("coach"),
                        "people[0].pending", equalTo(true));

        wiremock.verifyThat(postRequestedFor(urlPathEqualTo(ADMIN + "/users")).withRequestBody(equalToJson("""
                {"username":"nina@example.ch","email":"nina@example.ch","firstName":"Nina","lastName":"Keller","enabled":true,
                 "emailVerified":false,"requiredActions":["VERIFY_EMAIL","UPDATE_PASSWORD"]}""")));
        wiremock.verifyThat(putRequestedFor(urlPathEqualTo(ADMIN + "/users/u7/execute-actions-email")));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo(ADMIN + "/organizations/o1/members")).withRequestBody(containing("u7")));
        wiremock.verifyThat(putRequestedFor(urlPathEqualTo(ADMIN + "/organizations/o1/groups/g3/members/u7")));
        wiremock.verifyThat(0, putRequestedFor(urlPathEqualTo(ADMIN + "/organizations/o1/groups/g1/members/u7")));
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void roles_must_be_a_business_s() {
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"email\":\"nina@example.ch\",\"roles\":[\"admin\"]}")
                .when().put("/api/businesses/francois-marques/people").then().statusCode(400);
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"name\":\"X\"}")
                .when().put("/api/businesses/Not A Slug").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "olga", roles = "operator")
    void the_fees_of_the_businesses_with_their_names() {
        wiremock.register(get(urlPathEqualTo("/platform/fees")).willReturn(okJson("""
                {"from":"2026-12-01","to":"2026-12-04","businesses":[
                 {"business":"luisa-castaneda","currency":"chf","payments":2,"amount":25000,"fees":1250,"refunded":10000,"feesBack":500}]}""")));
        wiremock.register(get(urlPathEqualTo("/tenants")).willReturn(okJson("[{\"id\":\"luisa-castaneda\",\"name\":\"Luisa Castañeda\"}]")));
        given().when().get("/api/fees").then().statusCode(200)
                .body("businesses[0].name", equalTo("Luisa Castañeda"), "businesses[0].netFees", equalTo(750));
    }
}
