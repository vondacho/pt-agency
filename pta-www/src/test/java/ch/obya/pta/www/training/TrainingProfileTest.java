package ch.obya.pta.www.training;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import io.smallrye.mutiny.Uni;

/** The participant's own training profile (francois-marques in the tests). */
@QuarkusTest
class TrainingProfileTest {

    static final String ALICE = "20000000-0000-0000-0000-00000000000a";

    @InjectMock
    @RestClient
    TrainingClient training;

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void reads_their_own_without_the_coach_notes() {
        when(training.anamnesis(UUID.fromString(ALICE))).thenReturn(Uni.createFrom().item(Map.of("version", 2, "level", "BEGINNER",
                "review", Map.of("coach", "marco", "at", "2026-12-02T10:00:00Z", "notes", "Watch the knee"))));
        given().get("/api/me/training-profile").then().statusCode(200)
                .body("level", equalTo("BEGINNER")).body("review.at", equalTo("2026-12-02T10:00:00Z"))
                .body("review.notes", nullValue()).body("review.coach", nullValue());
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void has_none_yet() {
        when(training.anamnesis(any())).thenReturn(Uni.createFrom().failure(new WebApplicationException(404)));
        given().get("/api/me/training-profile").then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    @SuppressWarnings("unchecked")
    void submits_only_their_answers_for_themself() {
        when(training.submit(any(), any())).thenReturn(Uni.createFrom().item(Map.of("version", 1)));
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"level\":\"BEGINNER\",\"consent\":true,\"coach\":\"me\",\"reviewNotes\":\"fine\"}")
                .put("/api/me/training-profile").then().statusCode(200).body("version", equalTo(1));
        ArgumentCaptor<Map<String, Object>> sent = ArgumentCaptor.forClass(Map.class);
        verify(training).submit(eq(UUID.fromString(ALICE)), sent.capture());
        org.assertj.core.api.Assertions.assertThat(sent.getValue()).containsOnlyKeys("level", "consent");
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void says_why_answers_are_refused() {
        when(training.submit(any(), any())).thenReturn(Uni.createFrom().failure(new WebApplicationException(Response.status(400)
                .type("application/problem+json").entity(Map.of("status", 400, "detail", "The consent to the processing of health data is required.")).build())));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"level\":\"BEGINNER\"}")
                .put("/api/me/training-profile").then().statusCode(400)
                .body("detail", equalTo("The consent to the processing of health data is required."));
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void erases_it_from_the_site_only() {
        when(training.erase(any())).thenReturn(Uni.createFrom().voidItem());
        given().delete("/api/me/training-profile").then().statusCode(403);
        given().header("X-PTA-Request", "1").delete("/api/me/training-profile").then().statusCode(204);
        verify(training).erase(UUID.fromString(ALICE));
    }

    @Test
    void needs_signing_in() {
        given().get("/api/me/training-profile").then().statusCode(401);
    }
}
