package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Licence;

/** The packs the current business holds (bought), and those of its packs others bought. */
public interface LicenceRepository {

    Uni<List<Licence>> held();

    /** {@code null}: none of this pack. */
    Uni<Licence> heldOf(UUID pack);

    Uni<Licence> add(Licence licence);

    /** Who bought the current business's packs: the buyers' licences, the latest first. */
    Uni<List<Sale>> sales();

    record Sale(String buyer, Licence licence) {
    }
}
