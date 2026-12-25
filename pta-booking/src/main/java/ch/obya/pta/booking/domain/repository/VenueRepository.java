package ch.obya.pta.booking.domain.repository;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;

/** Places where sessions take place, each business its own. */
public interface VenueRepository {

    /** The venue, or a null item when unknown. */
    Uni<Venue> findOne(VenueId id);

    Uni<List<Venue>> findAllVenues();

    /** Registers or changes the venue. */
    Uni<Void> save(Venue venue);

    /** True when the venue was there. The sessions held there keep naming it. */
    Uni<Boolean> remove(VenueId id);
}
