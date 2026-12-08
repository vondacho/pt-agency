package ch.obya.pta.booking.infrastructure.data;

import java.time.Instant;
import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.infrastructure.data.postgresql.InstructorDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.VenueDocument;

/**
 * Writes development and test data, whatever the storage built: seeded documents replace those of the same id, each in
 * its business ({@code tenantId} of the document). Not for the application's own work: it goes through the repositories.
 */
public interface SeedWriter {

    Uni<Void> registry(List<InstructorDocument> instructors, List<VenueDocument> venues);

    Uni<Void> sessions(List<SessionDocument> sessions);

    /** A test's shortcut: the hold of the business's session ends at {@code until}. */
    Uni<Void> holdUntil(String tenant, String session, Instant until);
}
