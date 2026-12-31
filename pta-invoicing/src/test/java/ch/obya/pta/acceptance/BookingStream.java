package ch.obya.pta.acceptance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.nats.client.Connection;
import io.nats.client.JetStreamApiException;
import io.nats.client.Nats;
import io.nats.client.Options;
import io.quarkus.test.common.DevServicesContext;
import io.vertx.core.json.JsonObject;

/** The stream of pta-booking's messages, on the NATS server pta-invoicing is connected to. */
final class BookingStream {

    private static final String SUBJECTS = "pta.booking.";

    private BookingStream() {
    }

    private static Connection connect(Map<String, String> settings) throws IOException, InterruptedException {
        var nats = "quarkus.messaging.nats.connection.";
        return Nats.connect(new Options.Builder().server(settings.get(nats + "servers"))
                .userInfo(settings.get(nats + "username"), settings.get(nats + "password")).build());
    }

    /** pta-booking says so; it carries its type. */
    static void says(DevServicesContext services, JsonObject message) {
        try (var nats = connect(services.devServicesProperties())) {
            nats.jetStream().publish(SUBJECTS + message.getString("type"), message.encode().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JetStreamApiException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
