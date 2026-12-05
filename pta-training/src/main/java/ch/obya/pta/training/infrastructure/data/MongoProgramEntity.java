package ch.obya.pta.training.infrastructure.data;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Program;

/** A programme: one document, its sessions and blocks within. */
@MongoEntity(collection = "program")
public class MongoProgramEntity extends ReactivePanacheMongoEntityBase {

    public static class SessionDocument {
        public String name;
        public String notes;
        public List<BlockDocument> blocks;
    }

    public static class BlockDocument {
        public String exercise;
        public int sets;
        public Integer reps;
        public Integer seconds;
        public String load;
        public String tempo;
        public Integer restSeconds;
        public String notes;
    }

    @BsonId
    public String id;
    public String tenantId;
    /** absent: a template */
    public String customer;
    public String title;
    public String notes;
    public int weeks;
    public LocalDate start;
    public String status;
    public List<SessionDocument> sessions;
    public String author;
    public Instant updatedAt;

    static MongoProgramEntity of(String tenant, Program p) {
        var d = new MongoProgramEntity();
        d.id = p.id().toString();
        d.tenantId = tenant;
        d.customer = p.customer() == null ? null : p.customer().toString();
        d.title = p.title();
        d.notes = p.notes();
        d.weeks = p.weeks();
        d.start = p.start();
        d.status = p.status().name();
        d.sessions = p.sessions().stream().map(s -> {
            var sd = new SessionDocument();
            sd.name = s.name();
            sd.notes = s.notes();
            sd.blocks = s.blocks().stream().map(b -> {
                var bd = new BlockDocument();
                bd.exercise = b.exercise().toString();
                bd.sets = b.sets();
                bd.reps = b.reps();
                bd.seconds = b.seconds();
                bd.load = b.load();
                bd.tempo = b.tempo();
                bd.restSeconds = b.restSeconds();
                bd.notes = b.notes();
                return bd;
            }).toList();
            return sd;
        }).toList();
        d.author = p.author();
        d.updatedAt = p.updatedAt();
        return d;
    }

    Program toDomain() {
        return new Program(UUID.fromString(id), customer == null ? null : UUID.fromString(customer), title, notes, weeks,
                start, Program.Status.valueOf(status), sessions == null ? List.of() : sessions.stream()
                .map(s -> new Program.Session(s.name, s.notes, s.blocks == null ? List.of() : s.blocks.stream()
                        .map(b -> new Program.Block(UUID.fromString(b.exercise), b.sets, b.reps, b.seconds, b.load,
                                b.tempo, b.restSeconds, b.notes)).toList())).toList(),
                author, updatedAt);
    }
}
