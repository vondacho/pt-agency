package ch.obya.pta.www.training;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestResponse;
import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import io.smallrye.mutiny.Uni;

/** The participant's own programmes (francois-marques in the tests). */
@QuarkusTest
class ProgramsTest {

    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final String SQUAT = "70000000-0000-0000-0000-000000000001";

    @InjectMock
    @RestClient
    TrainingClient training;

    private void follows() {
        when(training.followed(UUID.fromString(ALICE))).thenReturn(Uni.createFrom().item(List.of(Map.of(
                "program", Map.of("id", "p1", "customer", ALICE, "title", "Strong back", "weeks", 6, "status", "ASSIGNED",
                        "author", "francois", "sessions", List.of(Map.of("name", "A", "blocks", List.of(Map.of("exercise", SQUAT, "sets", 3, "reps", 10))))),
                "exercises", Map.of(SQUAT, Map.of("id", SQUAT, "name", Map.of("en", "Goblet squat"), "author", "francois",
                        "visibility", "PRIVATE", "contraindications", List.of("KNEE"), "pictures", List.of(Map.of("name", "1.jpg"))))))));
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void reads_their_programmes_with_what_they_need_of_the_exercises() {
        follows();
        given().get("/api/me/programs").then().statusCode(200)
                .body("title", contains("Strong back"))
                .body("[0].sessions[0].blocks[0].reps", equalTo(10))
                .body("[0].author", nullValue()).body("[0].customer", nullValue())
                .body("[0].exercises.'%s'.name.en".formatted(SQUAT), equalTo("Goblet squat"))
                .body("[0].exercises.'%s'.pictures[0].name".formatted(SQUAT), equalTo("1.jpg"))
                .body("[0].exercises.'%s'.contraindications".formatted(SQUAT), nullValue())
                .body("[0].exercises.'%s'.author".formatted(SQUAT), nullValue());
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void sees_the_pictures_of_their_exercises_only() {
        follows();
        when(training.picture(UUID.fromString(SQUAT), "1.jpg")).thenReturn(Uni.createFrom().item(
                RestResponse.ResponseBuilder.ok(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}, "image/jpeg").build()));
        given().get("/api/me/programs/exercises/%s/pictures/1.jpg".formatted(SQUAT)).then().statusCode(200)
                .contentType("image/jpeg");
        var other = UUID.randomUUID();
        given().get("/api/me/programs/exercises/%s/pictures/1.jpg".formatted(other)).then().statusCode(404);
        verify(training, never()).picture(other, "1.jpg");
    }

    @Test
    void asks_to_sign_in() {
        given().get("/api/me/programs").then().statusCode(401);
        verify(training, never()).followed(any());
    }
}
