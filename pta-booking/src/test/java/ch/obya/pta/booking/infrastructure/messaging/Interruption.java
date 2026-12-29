package ch.obya.pta.booking.infrastructure.messaging;

import java.util.Collection;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import io.smallrye.mutiny.Uni;

/**
 * pta-booking stopping between what it saves and what it tells: from {@link #stop} to {@link #back}, nothing is sent by
 * whoever made the change. What was left behind is for the relay, as after a restart.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class Interruption extends NatsEventPublisher {

    private volatile boolean stopped;

    @Override
    public Uni<Void> announce(Collection<BookingEventMessage> messages) {
        return stopped ? Uni.createFrom().voidItem() : super.announce(messages);
    }

    public void stop() {
        stopped = true;
    }

    public void back() {
        stopped = false;
    }
}
