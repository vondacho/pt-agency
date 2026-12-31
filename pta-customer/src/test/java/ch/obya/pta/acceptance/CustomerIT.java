package ch.obya.pta.acceptance;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

/**
 * pta-customer as it is deployed: clients and their passes, counted as pta-booking says on NATS; invitations, gifts and
 * rewards, and the e-mails they send; accounts closed. The other services are played by Microcks.
 */
@QuarkusIntegrationTest
@TestProfile(AsDeployed.class)
@QuarkusTestResource(value = MailResource.class, restrictToAnnotatedClass = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CustomerIT {

    private static final Map<String, String> CLIENTS = new java.util.HashMap<>();
    private static final Map<String, String> OWNER = Map.of("kind", "OWNER", "id", "account-1", "name", "Fabien");

    DevServicesContext services;

    private static RequestSpecification calling(String caller) {
        return AsDeployed.calledBy(caller, "fabien-gerard").contentType("application/json");
    }

    private static RequestSpecification fabien() {
        return calling("pta-backoffice-portal");
    }

    private static RequestSpecification site() {
        return calling("pta-customers-portal");
    }

    private static String address(String name) {
        return name.toLowerCase() + "@example.test";
    }

    private static String signsUp(String name) {
        var id = site().body(Map.of("salutation", "Ms", "firstName", Map.of("content", name), "lastName", Map.of("content", "Novak"),
                "birth", Map.of("date", "1992-03-04"), "gender", "FEMALE", "email", Map.of("address", address(name)),
                "phone", Map.of("number", "079 123 45 67"),
                "delivery", Map.of("streetNo", "Rue du Lac 3", "zip", "1003", "city", "Lausanne", "country", "CH")))
                .post("/customers").then().statusCode(201).extract().<String>path("id");
        CLIENTS.put(name, id);
        return id;
    }

    private static JsonPath passes(String name) {
        return site().get("/customers/{id}/subscriptions", CLIENTS.get(name)).then().statusCode(200).extract().jsonPath();
    }

    /** Their latest e-mail; it may take a while: some are sent each minute. */
    private static JsonPath mail(String name, String subject) {
        AsDeployed.soon(() -> assertThat(MailResource.receivedBy(address(name))).extracting(m -> m.getString("Subject")).anyMatch(s -> s.contains(subject)));
        return MailResource.receivedBy(address(name)).stream().filter(m -> m.getString("Subject").contains(subject)).findFirst().orElseThrow();
    }

    private static String token(String name, String page) {
        var link = Pattern.compile("/" + page + "#([A-Za-z0-9_-]{43})\\b").matcher(mail(name, "").getString("Text"));
        assertThat(link.find()).isTrue();
        return link.group(1);
    }

    private JsonObject fromBooking(String type, String name) {
        return new JsonObject().put("id", UUID.randomUUID().toString()).put("type", type).put("occurredAt", Instant.now().toString())
                .put("tenant", "fabien-gerard").put("participant", CLIENTS.get(name));
    }

    @Test
    @Order(1)
    void a_client_signs_up_with_a_phone_number() {
        var alice = signsUp("Alice");
        fabien().get("/customers/{id}", alice).then().statusCode(200)
                .body("phone.number", equalTo("+41 79 123 45 67"), "delivery.city", equalTo("Lausanne"), "birth.date", equalTo("1992-03-04"));
        fabien().queryParam("lastName", "eq:Novak").get("/customers").then().statusCode(200).body("id.id", contains(alice));
        site().body(Map.of("language", "de")).put("/customers/{id}/language", alice).then().statusCode(204);
    }

    @Test
    @Order(2)
    void a_class_is_taken_from_a_pass_and_given_back() {
        calling("pta-invoicing").body(Map.of("articleId", World.CARD)).put("/customers/{id}/purchases/{order}", CLIENTS.get("Alice"), UUID.randomUUID())
                .then().statusCode(200);
        var pass = passes("Alice").getString("[0].id.id");
        assertThat(passes("Alice").getInt("[0].credits")).isEqualTo(10);

        var session = UUID.randomUUID().toString();
        BookingStream.says(services, fromBooking("SubscriptionCharged", "Alice").put("session", session).put("subscription", pass));
        AsDeployed.soon(() -> assertThat(passes("Alice").getInt("[0].credits")).isEqualTo(9));
        BookingStream.says(services, fromBooking("SubscriptionCredited", "Alice").put("session", session).put("subscription", pass));
        AsDeployed.soon(() -> assertThat(passes("Alice").getInt("[0].credits")).isEqualTo(10));
    }

    @Test
    @Order(3)
    void a_pass_asked_for_at_the_desk_is_confirmed() {
        var bob = signsUp("Bob");
        site().body(Map.of("articleId", World.CARD)).post("/customers/{id}/subscription-requests", bob).then().statusCode(201);
        var request = fabien().get("/customers/{id}/subscription-requests", bob).then().statusCode(200).extract().<String>path("[0].id");
        fabien().post("/customers/{id}/subscription-requests/{request}/confirmation", bob, request).then().statusCode(200);
        assertThat(passes("Bob").getList("credits")).asList().containsExactly(10);
    }

    @Test
    @Order(4)
    void who_is_invited_gets_a_free_class_and_who_invited_a_reward() {
        fabien().body(Map.of("sessions", List.of(World.BOOTCAMP), "clientsMayInvite", true, "perClientPerYear", 5, "perCoachPerYear", 5, "perStaffPerYear", 5))
                .put("/invitation-settings").then().statusCode(200);
        fabien().body(Map.of("forInvitations", true, "forGifts", Map.of(World.YEARLY, 1))).put("/reward-settings").then().statusCode(200);
        site().body(Map.of("address", address("Carol"), "language", "en", "inviter", Map.of("kind", "CUSTOMER", "id", CLIENTS.get("Alice"))))
                .post("/invitations").then().statusCode(201);

        var token = token("Carol", "invitation");
        site().body(Map.of("token", token)).post("/invitations/lookup").then().statusCode(200);
        site().body(Map.of("token", token, "customer", signsUp("Carol"), "session", World.BOOTCAMP, "registering", true))
                .post("/invitations/acceptance").then().statusCode(200);

        BookingStream.says(services, fromBooking("SubscriptionCharged", "Carol").put("session", UUID.randomUUID().toString())
                .put("subscription", passes("Carol").getString("[0].id.id")));
        AsDeployed.soon(() -> site().queryParam("client", CLIENTS.get("Alice")).get("/rewards").then().statusCode(200).body("state", hasItem("TO_CHOOSE")));
        var reward = site().queryParam("client", CLIENTS.get("Alice")).get("/rewards").then().extract().<String>path("[0].id");
        site().body(Map.of("client", CLIENTS.get("Alice"), "session", World.BOOTCAMP)).post("/rewards/{id}/choice", reward).then().statusCode(204);
        assertThat(passes("Alice").getList("")).hasSize(2);
    }

    @Test
    @Order(5)
    void a_gift_is_paid_sent_and_used() {
        var gift = fabien().body(Map.of("address", address("Dora"), "language", "fr", "article", World.CARD, "giver", OWNER, "message", "Bon anniversaire !"))
                .post("/gifts").then().statusCode(201).extract().<String>path("id");
        var token = token("Dora", "gift");
        assertThat(mail("Dora", "").getString("Text")).contains("Bon anniversaire !");
        site().body(Map.of("token", token, "customer", signsUp("Dora"))).post("/gifts/acceptance").then().statusCode(200);
        fabien().get("/gifts/{id}", gift).then().statusCode(200).body("state", equalTo("USED"));
        assertThat(passes("Dora").getList("credits")).asList().containsExactly(10);
    }

    @Test
    @Order(6)
    void a_client_is_told_in_their_language_that_a_class_is_cancelled() {
        var start = LocalDateTime.of(LocalDate.now().getYear() + 2, 1, 7, 18, 30);
        BookingStream.says(services, fromBooking("ClientNews", "Alice").put("news", "CANCELLED").put("word", "Bis bald!").put("sessions", new JsonArray()
                .add(new JsonObject().put("id", UUID.randomUUID().toString()).put("article", World.BOOTCAMP).put("title", "Bootcamp")
                        .put("start", start.toString()).put("stop", start.plusHours(1).toString()).put("place", "Parc de Milan")
                        .put("status", "BOOKED").put("paid", "NOTHING"))));
        var mail = mail("Alice", "Abgesagt: Bootcamp");
        assertThat(mail.getString("From.Name")).isEqualTo("Fabien Gérard");
        assertThat(mail.getString("Text")).contains("18:30–19:30", "Bis bald!");
        assertThat(mail.getString("HTML")).contains("<html lang=\"de\">");
    }

    @Test
    @Order(7)
    void who_joins_the_team_is_welcomed() {
        fabien().body(Map.of("address", address("Lea"), "roles", List.of("COACH"))).post("/team-welcomes").then().statusCode(204);
        assertThat(mail("Lea", "Fabien Gérard").getString("Text")).contains("comme coach.");
    }

    @Test
    @Order(8)
    void a_client_closes_their_account() {
        var alice = CLIENTS.get("Alice");
        site().get("/customers/{id}/closure", alice).then().statusCode(200).body("closed", equalTo(false));
        site().body(Map.of("by", "CLIENT")).post("/customers/{id}/closure", alice).then().statusCode(200).body("closed", equalTo(true));
        AsDeployed.soon(() -> site().get("/customers/{id}/closure", alice).then().statusCode(200).body("settled", equalTo(true)));
        site().queryParam("by", "CLIENT").delete("/customers/{id}/closure", alice).then().statusCode(204);
        fabien().get("/customers/{id}", alice).then().statusCode(200).body("firstName.content", equalTo("Alice"));
    }

    @Test
    @Order(9)
    void the_owner_has_a_former_client_forgotten() {
        var alice = CLIENTS.get("Alice");
        fabien().post("/customers/{id}/erasure", alice).then().statusCode(409).body("code", equalTo("AccountNotClosed"));
        site().body(Map.of("by", "CLIENT")).post("/customers/{id}/closure", alice).then().statusCode(200);
        AsDeployed.soon(() -> site().get("/customers/{id}/closure", alice).then().statusCode(200).body("settled", equalTo(true)));
        // the back office's only
        site().post("/customers/{id}/erasure", alice).then().statusCode(403);
        fabien().post("/customers/{id}/erasure", alice).then().statusCode(204);
        fabien().get("/customers/{id}", alice).then().statusCode(200).body("closing.erased", equalTo(true)).body("firstName", org.hamcrest.Matchers.nullValue());
    }

    /** Last: what the others wrote. */
    @Test
    @Order(Integer.MAX_VALUE)
    void every_kind_of_thing_kept_was_written() {
        AsDeployed.everyTableWasWritten(services);
    }
}
