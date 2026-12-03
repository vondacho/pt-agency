package ch.obya.pta.booking.infrastructure.data;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.vo.DaysOff;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.OpeningHours;

/** An instructor's availability: one document, whose id is the instructor's. */
@MongoEntity(collection = "availability")
public class MongoAvailabilityEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business the availability belongs to. */
    public String tenantId;
    public List<HoursDocument> week = new ArrayList<>();
    public List<DaysOffDocument> daysOff = new ArrayList<>();
    public int bufferMinutes;
    public int noticeMinutes;
    public int stepMinutes;
    public Set<String> homeAreas = new HashSet<>();

    public static class HoursDocument {
        public DayOfWeek day;
        public LocalTime from;
        public LocalTime to;
        public Set<Format> formats = new HashSet<>();
    }

    public static class DaysOffDocument {
        public LocalDate from;
        public LocalDate to;
        public String note;
    }

    Availability toDomain() {
        return new Availability(
                new InstructorId(UUID.fromString(id)),
                week.stream().map(h -> new OpeningHours(h.day, h.from, h.to, h.formats)).toList(),
                daysOff.stream().map(d -> new DaysOff(d.from, d.to, d.note)).toList(),
                Duration.ofMinutes(bufferMinutes), Duration.ofMinutes(noticeMinutes), Duration.ofMinutes(stepMinutes),
                homeAreas);
    }

    MongoAvailabilityEntity set(Availability a) {
        id = a.instructor().id().toString();
        week = a.week().stream().map(h -> {
            var d = new HoursDocument();
            d.day = h.day();
            d.from = h.from();
            d.to = h.to();
            d.formats = new HashSet<>(h.formats());
            return d;
        }).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        daysOff = a.daysOff().stream().map(o -> {
            var d = new DaysOffDocument();
            d.from = o.from();
            d.to = o.to();
            d.note = o.note();
            return d;
        }).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        bufferMinutes = (int) a.buffer().toMinutes();
        noticeMinutes = (int) a.notice().toMinutes();
        stepMinutes = (int) a.step().toMinutes();
        homeAreas = new HashSet<>(a.homeAreas());
        return this;
    }
}
