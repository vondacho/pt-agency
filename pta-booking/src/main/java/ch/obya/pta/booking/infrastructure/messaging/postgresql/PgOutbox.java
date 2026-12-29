package ch.obya.pta.booking.infrastructure.messaging.postgresql;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.SqlClient;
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

    private static final Logger LOG = Logger.getLogger(PgOutbox.class);

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Override
    public Uni<Void> keep(BookingEventMessage message) {
        return keep(pool, List.of(message));
    }

    /** Keeps the messages, in that order, within {@code tx}: the transaction of the change they tell. */
    public Uni<Void> keep(SqlClient tx, Collection<BookingEventMessage> messages) {
        return Multi.createFrom().iterable(messages)
                // the clock, not the transaction's time: it tells them apart
                .onItem().transformToUniAndConcatenate(message -> tx.preparedQuery("""
                                insert into booking.outbox (id, kept_at, message) values ($1, clock_timestamp(), $2::text::jsonb)
                                on conflict (id) do update set kept_at = excluded.kept_at, message = excluded.message""")
                        .execute(Tuple.of(message.id().toString(), write(message))))
                .collect().last()
                .replaceWithVoid();
    }

    @Override
    public Uni<List<BookingEventMessage>> kept(Duration atLeast) {
        return pool.preparedQuery("select id, message::text from booking.outbox"
                        + " where kept_at <= clock_timestamp() - $1 * interval '1 millisecond' order by kept_at, id")
                .execute(Tuple.of((double) atLeast.toMillis()))
                .map(rows -> {
                    var out = new ArrayList<BookingEventMessage>();
                    rows.forEach(r -> {
                        try {
                            out.add(json.readValue(r.getString(1), BookingEventMessage.class));
                        } catch (JacksonException e) {
                            LOG.errorf("outbox: %s cannot be read, it stays there: %s", r.getString(0), e.getMessage());
                        }
                    });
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
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }
}
