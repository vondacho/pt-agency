package ch.obya.pta.customer.application;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

import static ch.obya.pta.customer.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The welcome does not leave: the back office is told, so that the owner tells them otherwise. */
@QuarkusTest
class TeamNotToldTest {

    @InjectMock
    TeamMail mail;
    @InjectMock
    BusinessDirectory directory;

    @Test
    void it_is_said() {
        when(directory.current()).thenReturn(Uni.createFrom().item(new BusinessDirectory.Business("Silent", "silent.test", List.of("en"), "en", null, false)));
        when(mail.send(any(), any(), any())).thenReturn(Uni.createFrom().failure(new IllegalStateException("550 no such user")));
        ask("""
                {"address":"lea@example.test","roles":["COACH"]}""", 502);
        ask("""
                {"address":"lea@example.test","roles":[]}""", 400);
        ask("""
                {"address":"nobody","roles":["COACH"]}""", 400);
    }

    @Test
    void of_a_second_factor_too() {
        when(directory.current()).thenReturn(Uni.createFrom().item(new BusinessDirectory.Business("Silent", "silent.test", List.of("en"), "en", null, false)));
        when(mail.factorRemoved(any(), any(), any())).thenReturn(Uni.createFrom().failure(new IllegalStateException("550 no such user")));
        askFor("/second-factor-removals", """
                {"address":"lea@example.test","language":"fr"}""", 502);
        askFor("/second-factor-removals", "{}", 400);
        // a language the business does not speak: its own
        verify(mail).factorRemoved(eq("lea@example.test"), eq("en"), any());
    }

    private static void ask(String body, int status) {
        askFor("/team-welcomes", body, status);
    }

    private static void askFor(String path, String body, int status) {
        var answer = as("silent").contentType("application/json").body(body).when().post(path).then().statusCode(status);
        if (status == 502) answer.body("code", equalTo("EmailNotSent"));
    }
}
