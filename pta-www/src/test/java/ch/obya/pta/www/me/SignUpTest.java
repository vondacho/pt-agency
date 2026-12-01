package ch.obya.pta.www.me;

import java.util.List;
import java.util.UUID;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.oidc.OidcSession;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import io.smallrye.mutiny.Uni;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Signing up: the participant's profile, then the account linked to the participant (new or already known). */
@QuarkusTest
class SignUpTest {

    static final String ACCOUNT = "kc-erin";
    static final UUID NEW = UUID.randomUUID();
    static final UUID KNOWN = UUID.randomUUID();

    static final String PROFILE = """
            {"salutation":"Ms","birth":"1992-03-04","gender":"FEMALE","phone":"+41791112233",
             "delivery":{"streetNo":"Rue du Lac 3","zip":"1003","city":"Lausanne","country":"CH"}}""";

    @InjectMock
    @RestClient
    CustomerDirectory directory;

    @InjectMock
    KeycloakAccounts accounts;

    @InjectMock
    OidcSession session;

    @BeforeEach
    void stubs() {
        when(directory.byEmail(anyString())).thenReturn(Uni.createFrom().item(List.of()));
        when(directory.create(any())).thenReturn(Uni.createFrom().item(new CustomerClient.Ref(NEW)));
        when(accounts.linkedTo(any())).thenReturn(Uni.createFrom().item(List.of()));
        when(accounts.link(anyString(), any())).thenReturn(Uni.createFrom().voidItem());
        when(session.logout()).thenReturn(Uni.createFrom().voidItem());
    }

    private static io.restassured.response.ValidatableResponse signUp(String body) {
        return given().contentType("application/json").header("X-PTA-Request", "1").body(body)
                .when().post("/api/me/participant").then();
    }

    @Test
    @TestSecurity(user = "erin@example.test")
    @OidcSecurity(claims = {@Claim(key = "sub", value = ACCOUNT), @Claim(key = "email", value = "erin@example.test"),
            @Claim(key = "email_verified", value = "true"), @Claim(key = "given_name", value = "Erin"),
            @Claim(key = "family_name", value = "Novak")})
    void a_new_participant_is_created_from_the_account_and_the_profile_then_linked() {
        signUp(PROFILE).statusCode(201).body("participant", equalTo(NEW.toString()), "known", equalTo(false));

        verify(directory).byEmail("eq:erin@example.test");
        verify(directory).create(argThat(c -> c.firstName().content().equals("Erin") && c.lastName().content().equals("Novak")
                && c.email().address().equals("erin@example.test") && c.birth().date().toString().equals("1992-03-04")
                && c.gender().equals("FEMALE") && c.delivery().city().equals("Lausanne") && c.phone().number().equals("+41791112233")));
        verify(accounts).link(ACCOUNT, NEW);
    }

    @Test
    @TestSecurity(user = "erin@example.test")
    @OidcSecurity(claims = {@Claim(key = "sub", value = ACCOUNT), @Claim(key = "email", value = "erin@example.test"),
            @Claim(key = "email_verified", value = "true"), @Claim(key = "given_name", value = "Erin"),
            @Claim(key = "family_name", value = "Novak")})
    void a_participant_known_at_the_desk_by_their_e_mail_is_linked_not_created_again() {
        when(directory.byEmail("eq:erin@example.test"))
                .thenReturn(Uni.createFrom().item(List.of(new CustomerDirectory.Found(new CustomerClient.Ref(KNOWN)))));

        signUp(PROFILE).statusCode(201).body("participant", equalTo(KNOWN.toString()), "known", equalTo(true));

        verify(directory, never()).create(any());
        verify(accounts).link(ACCOUNT, KNOWN);
    }

    @Test
    @TestSecurity(user = "erin@example.test")
    @OidcSecurity(claims = {@Claim(key = "sub", value = ACCOUNT), @Claim(key = "email", value = "erin@example.test"),
            @Claim(key = "email_verified", value = "true"), @Claim(key = "given_name", value = "Erin"),
            @Claim(key = "family_name", value = "Novak")})
    void a_known_participant_already_linked_to_another_account_is_not_taken_over() {
        when(directory.byEmail("eq:erin@example.test"))
                .thenReturn(Uni.createFrom().item(List.of(new CustomerDirectory.Found(new CustomerClient.Ref(KNOWN)))));
        when(accounts.linkedTo(KNOWN)).thenReturn(Uni.createFrom().item(List.of(new KeycloakAccounts.Account("kc-other", "other"))));

        signUp(PROFILE).statusCode(409).body("detail", equalTo("Another account is linked to your participant record: please contact the agency."));
        verify(accounts, never()).link(anyString(), any());
    }

    @Test
    @TestSecurity(user = "erin@example.test")
    @OidcSecurity(claims = {@Claim(key = "sub", value = ACCOUNT), @Claim(key = "email", value = "erin@example.test"),
            @Claim(key = "email_verified", value = "false"), @Claim(key = "given_name", value = "Erin"),
            @Claim(key = "family_name", value = "Novak")})
    void the_e_mail_must_be_confirmed_first() {
        signUp(PROFILE).statusCode(403).body("detail", equalTo("Please confirm your e-mail address first: follow the link we sent you."));
        verify(directory, never()).byEmail(anyString());
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = {@Claim(key = "sub", value = "kc-alice"), @Claim(key = "email", value = "alice@example.ch"),
            @Claim(key = "email_verified", value = "true"), @Claim(key = "customer_id", value = "20000000-0000-0000-0000-00000000000a")})
    void a_linked_account_cannot_sign_up_again() {
        signUp(PROFILE).statusCode(409);
        verify(accounts, never()).link(anyString(), any());
    }

    @Test
    @TestSecurity(user = "erin@example.test")
    @OidcSecurity(claims = {@Claim(key = "sub", value = ACCOUNT), @Claim(key = "email", value = "erin@example.test"),
            @Claim(key = "email_verified", value = "true"), @Claim(key = "given_name", value = "Erin"),
            @Claim(key = "family_name", value = "Novak")})
    void an_incomplete_profile_or_a_missing_header_is_refused() {
        signUp("{\"birth\":\"1992-03-04\",\"gender\":\"FEMALE\"}").statusCode(400);
        signUp(PROFILE.replace("1992-03-04", "2999-01-01")).statusCode(400).body("detail", equalTo("The birth date must be in the past."));
        given().contentType("application/json").body(PROFILE).when().post("/api/me/participant").then().statusCode(403);
        verify(directory, never()).create(any());
    }

    @Test
    void anonymous_visitors_cannot_sign_up() {
        signUp(PROFILE).statusCode(401);
    }

    @Test
    @TestSecurity(user = "erin@example.test")
    @OidcSecurity(claims = {@Claim(key = "sub", value = ACCOUNT)})
    void refreshing_the_session_ends_pta_www_s_own_session() {
        given().header("X-PTA-Request", "1").when().post("/api/me/session/refresh").then().statusCode(204);
        verify(session).logout();
        given().when().post("/api/me/session/refresh").then().statusCode(403);
    }
}
