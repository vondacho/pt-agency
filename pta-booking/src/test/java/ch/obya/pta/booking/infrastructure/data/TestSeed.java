package ch.obya.pta.booking.infrastructure.data;

import java.time.LocalDate;
import java.util.List;

import jakarta.annotation.Priority;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import com.mongodb.client.model.Filters;

import io.quarkus.runtime.StartupEvent;

/**
 * Test-only sessions for the booking flow tests, 30 days ahead: outside the periods the list tests look at.
 * Written again at each start, after the dev seed.
 */
@Singleton
public class TestSeed {

    void onStart(@Observes @Priority(jakarta.interceptor.Interceptor.Priority.APPLICATION + 100) StartupEvent event) {
        var day = LocalDate.now().plusDays(30);
        var sessions = List.of(
                DevSeed.session("f0000000-0000-0000-0000-000000000001", DevSeed.PERSONAL, "Private (book, wait, cancel)", day, "07:00", "08:00", 60, "Studio A", 1, 1),
                DevSeed.session("f0000000-0000-0000-0000-000000000002", DevSeed.HIIT, "Group (no subscription)", day, "18:00", "19:00", 60, "Studio B", 2, 5),
                DevSeed.session("f0000000-0000-0000-0000-000000000003", DevSeed.HIIT, "Group (customer down)", day, "19:00", "20:00", 60, "Studio B", 2, 5),
                DevSeed.session("f0000000-0000-0000-0000-000000000004", DevSeed.BOOTCAMP, "Bootcamp (pre-booking)", day, "10:00", "11:00", 60, "City park", 3, 20),
                DevSeed.session("f0000000-0000-0000-0000-000000000005", DevSeed.BOOTCAMP, "Bootcamp (cancellation)", day, "12:00", "13:00", 60, "City park", 1, 10));
        MongoSessionEntity.delete(Filters.in("_id", sessions.stream().map(s -> s.id).toList()))
                .flatMap(n -> MongoSessionEntity.persist(sessions))
                .await().indefinitely();
    }
}
