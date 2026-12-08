package ch.obya.pta.booking.infrastructure.messaging.postgresql;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage;
import ch.obya.pta.booking.infrastructure.messaging.Outbox;

/**
 * The outbox in PostgreSQL (table {@code booking.outbox}): a message per row, as JSONB. The MongoDB outbox replaces it
 * with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgOutbox implements Outbox {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Override
    public Uni<Void> keep(BookingEventMessage message) {
        return pool.preparedQuery("""
                        insert into booking.outbox (id, kept_at, message) values ($1, now(), $2::text::jsonb)
                        on conflict (id) do update set kept_at = now(), message = excluded.message""")
                .execute(Tuple.of(message.id().toString(), write(message)))
                .replaceWithVoid();
    }

    @Override
    public Uni<List<BookingEventMessage>> kept() {
        return pool.query("select message::text from booking.outbox order by kept_at, id").execute()
                .map(rows -> {
                    var out = new ArrayList<BookingEventMessage>();
                    rows.forEach(r -> out.add(read(r.getString(0))));
                    return out;
                });
    }

    @Override
    public Uni<Void> sent(UUID message) {
        return pool.preparedQuery("delete from booking.outbox where id = $1").execute(Tuple.of(message.toString())).replaceWithVoid();
    }

    private String write(BookingEventMessage message) {
        try {
            return json.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private BookingEventMessage read(String message) {
        try {
            return json.readValue(message, BookingEventMessage.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
