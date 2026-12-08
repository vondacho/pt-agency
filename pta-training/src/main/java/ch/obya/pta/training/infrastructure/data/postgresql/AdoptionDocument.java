package ch.obya.pta.training.infrastructure.data.postgresql;

import java.time.Instant;
import java.util.UUID;

import ch.obya.pta.training.domain.Adoption;

/** A business's adoption of another's exercise; id {@code <business>/<exercise>}. */
public class AdoptionDocument {
    public String id;
    public String exercise;
    public String owner;
    public String kind;
    public String source;
    public Instant at;

    public static AdoptionDocument of(String tenant, Adoption a) {
        var d = new AdoptionDocument();
        d.id = tenant + "/" + a.exercise();
        d.exercise = a.exercise().toString();
        d.owner = a.owner();
        d.kind = a.kind().name();
        d.source = a.source().toString();
        d.at = a.at();
        return d;
    }

    public Adoption toDomain() {
        return new Adoption(UUID.fromString(exercise), owner, Adoption.Kind.valueOf(kind), UUID.fromString(source), at);
    }
}
