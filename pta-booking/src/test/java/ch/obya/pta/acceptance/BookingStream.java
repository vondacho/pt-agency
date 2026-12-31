package ch.obya.pta.acceptance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.nats.client.Connection;
import io.nats.client.JetStreamApiException;
import io.nats.client.Nats;
import io.nats.client.Options;
import io.nats.client.PushSubscribeOptions;
import io.quarkus.test.common.DevServicesContext;
import io.vertx.core.json.JsonObject;

/** The stream of pta-booking's messages, on the NATS server pta-booking is connected to. */
final class BookingStream {

    private static final String SUBJECTS = "pta.booking.";

    private BookingStream() {
    }

    private static Connection connect(Map<String, String> settings) throws IOException, InterruptedException {
        var nats = "quarkus.messaging.nats.connection.";
        return Nats.connect(new Options.Builder().server(settings.get(nats + "servers"))
                .userInfo(settings.get(nats + "username"), settings.get(nats + "password")).build());
    }

    /** All that was said so far, the first first. */
    static List<JsonObject> said(DevServicesContext services) {
        try (var nats = connect(services.devServicesProperties())) {
            var all = nats.jetStream().subscribe(SUBJECTS + ">", PushSubscribeOptions.builder().ordered(true).build());
            var said = new ArrayList<JsonObject>();
            for (var next = all.nextMessage(Duration.ofSeconds(2)); next != null; next = all.nextMessage(Duration.ofMillis(300))) {
                said.add(new JsonObject(new String(next.getData(), StandardCharsets.UTF_8)));
            }
            return said;
        } catch (IOException | JetStreamApiException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
