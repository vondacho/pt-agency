package ch.obya.pta.booking.infrastructure.data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;

import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.infrastructure.data.postgresql.InstructorDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.VenueDocument;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

import ch.obya.pta.booking.domain.entity.Booking;

/**
 * Development and test data only, written again at each start: sessions over the coming two weeks, relative to
 * today, for two businesses: François Marques' personal training ({@link #FRANCOIS}, the default of
 * {@link #session}) and Luisa Castañeda's Zumba classes ({@link #LUISA}). Article ids match pta-shopping's seeded
 * articles, participant and subscription ids pta-customer's.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    public static final String FRANCOIS = "francois-marques";
    public static final String LUISA = "luisa-castaneda";

    static final String LEA = "60000000-0000-0000-0000-000000000001";
    static final String MARCO = "60000000-0000-0000-0000-000000000002";
    static final String STUDIO = "70000000-0000-0000-0000-000000000001";
    static final String PARC = "70000000-0000-0000-0000-000000000002";

    static final String PERSONAL = "10000000-0000-0000-0000-000000000001";
    static final String HIIT = "10000000-0000-0000-0000-000000000002";
    static final String BOOTCAMP = "10000000-0000-0000-0000-000000000003";
    static final String MOBILITY = "10000000-0000-0000-0000-000000000004";

    // Luisa Castañeda: herself, her studio, her classes (pta-shopping's Zumba and Zumba Gold)
    static final String LUISA_COACH = "61000000-0000-0000-0000-000000000001";
    static final String LUISA_STUDIO = "71000000-0000-0000-0000-000000000001";
    // Léa teaches Zumba Gold at Luisa's too: an instructor there, with the same account
    static final String LUISA_LEA = "61000000-0000-0000-0000-000000000002";

    // the coaches' accounts on the platform (pta-auth/zitadel/setup/dev.json: lea, marco, luisa), the same in every business
    public static final String LEA_ACCOUNT = "c0000000-0000-0000-0000-000000000001";
    public static final String MARCO_ACCOUNT = "c0000000-0000-0000-0000-000000000002";
    public static final String LUISA_ACCOUNT = "c0000000-0000-0000-0000-000000000003";
    static final String ZUMBA = "11000000-0000-0000-0000-000000000001";
    static final String ZUMBA_GOLD = "11000000-0000-0000-0000-000000000002";

    @Inject
    SeedWriter seeds;

    @Inject
    AvailabilityRepository availabilities;

    @Inject
    ch.obya.pta.booking.application.EquipmentService equipment;

    @Inject
    ch.obya.pta.booking.application.EquipmentPlanService plan;

    @Inject
    Tenants tenants;

    /** Written through the seed writer and the repositories: the same with either storage. */
    void onStart(@Observes StartupEvent event) {
        var today = LocalDate.now();
        var instructors = new ArrayList<>(instructors());
        instructors.add(of(LUISA, account(LUISA_ACCOUNT, instructor(LUISA_COACH, "Luisa Castañeda",
                "Coach sportif et instructrice Zumba, Luisa transmet la joie du mouvement : chacun danse à son rythme."))));
        instructors.add(of(LUISA, account(LEA_ACCOUNT, instructor(LUISA_LEA, "Léa Dubois",
                "Coach sportive, Léa anime la Zumba Gold du mercredi : en douceur, pour tous les âges."))));
        var venues = new ArrayList<>(venues());
        venues.add(of(LUISA, venue(LUISA_STUDIO, "Salle de danse", "Lausanne",
                "Salle au rez-de-chaussée, vestiaires sur place.", null, 46.5236, 6.6296)));
        var sessions = new ArrayList<>(sessions(today));
        sessions.addAll(zumba(today));
        seeds.registry(instructors, venues).flatMap(x -> seeds.sessions(sessions)).await().indefinitely();
        tenants.run(TenantId.of(FRANCOIS), () -> availabilities.save(availability())).await().indefinitely();
        tenants.run(TenantId.of(FRANCOIS), () -> equip("Yoga mats", "80000000-0000-0000-0000-000000000001", STUDIO, 14)
                .flatMap(x -> equip("Kettlebells 12 kg", "80000000-0000-0000-0000-000000000002", STUDIO, 6))
                .flatMap(x -> need(HIIT, "80000000-0000-0000-0000-000000000001"))).await().indefinitely();
        tenants.run(TenantId.of(LUISA), () -> equip("Speaker", "81000000-0000-0000-0000-000000000001", LUISA_STUDIO, 1)
                .flatMap(x -> equip("Reformer", "81000000-0000-0000-0000-000000000002", LUISA_STUDIO, 3, true, 12, new java.math.BigDecimal("2400")))).await().indefinitely();
    }

    /** One for each participant. */
    private io.smallrye.mutiny.Uni<Void> need(String article, String equipment) {
        var need = new ch.obya.pta.booking.domain.vo.EquipmentNeeds.Need(java.util.UUID.fromString(equipment), 1,
                ch.obya.pta.booking.domain.vo.EquipmentNeeds.Per.PARTICIPANT, java.time.LocalDateTime.now());
        return plan.need(new ch.obya.pta.booking.domain.vo.EquipmentNeeds(
                new ch.obya.pta.booking.domain.vo.ArticleId(java.util.UUID.fromString(article)), java.util.List.of(need))).replaceWithVoid();
    }

    /** Added once: unlike the other seeds, its counts and history stay over the restarts. */
    private io.smallrye.mutiny.Uni<Void> equip(String name, String id, String venue, int quantity) {
        return equip(name, id, venue, quantity, false, null, null);
    }

    /** @param price what one cost, a year ago: its maintenance is then due */
    private io.smallrye.mutiny.Uni<Void> equip(String name, String id, String venue, int quantity, boolean labelled, Integer months,
                                               java.math.BigDecimal price) {
        var key = java.util.UUID.fromString(id);
        var add = new ch.obya.pta.booking.domain.vo.EquipmentChange(ch.obya.pta.booking.domain.vo.EquipmentChange.Kind.ADDED,
                java.util.UUID.fromString(venue), ch.obya.pta.booking.domain.aggregate.Equipment.Health.GOOD, quantity, null, null, null);
        return equipment.describe(key, new ch.obya.pta.booking.application.EquipmentService.Described(name, null, false, labelled ? true : null, price == null ? null : 8, months))
                .flatMap(r -> r.added() ? equipment.change(key, add, null, null, null, price == null ? null
                        : new ch.obya.pta.booking.application.EquipmentService.Bought(LocalDate.now().minusYears(1), price)).replaceWithVoid() : io.smallrye.mutiny.Uni.createFrom().voidItem());
    }

    /**
     * Luisa's classes: Zumba on Tuesday and Thursday evenings, Zumba Gold on Wednesday mornings, over the coming two
     * weeks; her participants {@code 2100…000n} book with their card {@code 3100…000n}.
     */
    static List<SessionDocument> zumba(LocalDate today) {
        var all = new ArrayList<SessionDocument>();
        for (int d = 1, n = 1; d <= 14; d++) {
            var day = today.plusDays(d);
            switch (day.getDayOfWeek()) {
                case TUESDAY, THURSDAY -> all.add(session("01000000-0000-0000-0000-%012d".formatted(n++), ZUMBA, "Zumba",
                        day, "19:00", "20:00", 60, "Salle de danse", 4, 20));
                case WEDNESDAY -> all.add(session("01000000-0000-0000-0000-%012d".formatted(n++), ZUMBA_GOLD, "Zumba Gold",
                        day, "10:00", "11:00", 60, "Salle de danse", 3, 15));
                default -> { }
            }
        }
        if (!all.isEmpty()) {
            var first = all.getFirst();
            var bookedAt = first.day.minusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
            for (int p = 1; p <= 2; p++) {
                var b = new SessionDocument.BookingDocument();
                b.participantId = "21000000-0000-0000-0000-%012d".formatted(p);
                b.subscriptionId = "31000000-0000-0000-0000-%012d".formatted(p);
                b.status = Booking.Status.PREBOOKED;
                b.bookedAt = bookedAt.plusSeconds(60L * p);
                first.bookings.add(b);
            }
        }
        all.forEach(s -> {
            s.tenantId = LUISA;
            s.instructorId = ZUMBA_GOLD.equals(s.articleId) ? LUISA_LEA : LUISA_COACH;
            s.venueId = LUISA_STUDIO;
        });
        return all;
    }

    /**
     * Léa takes appointments on weekdays, 07:00-12:00 and 14:00-20:00, and on Saturday mornings at home or in the gym;
     * 30 minutes between two sessions, booked 12 hours ahead at least; home visits in Lausanne (postcodes 10xx).
     */
    static ch.obya.pta.booking.domain.aggregate.Availability availability() {
        var week = new java.util.ArrayList<ch.obya.pta.booking.domain.vo.OpeningHours>();
        for (var day : java.util.EnumSet.range(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.FRIDAY)) {
            week.add(new ch.obya.pta.booking.domain.vo.OpeningHours(day, java.time.LocalTime.of(7, 0), java.time.LocalTime.of(12, 0), null));
            week.add(new ch.obya.pta.booking.domain.vo.OpeningHours(day, java.time.LocalTime.of(14, 0), java.time.LocalTime.of(20, 0), null));
        }
        week.add(new ch.obya.pta.booking.domain.vo.OpeningHours(java.time.DayOfWeek.SATURDAY, java.time.LocalTime.of(9, 0), java.time.LocalTime.of(13, 0),
                java.util.Set.of(ch.obya.pta.booking.domain.vo.Format.HOME, ch.obya.pta.booking.domain.vo.Format.GYM)));
        return new ch.obya.pta.booking.domain.aggregate.Availability(
                new ch.obya.pta.booking.domain.vo.InstructorId(java.util.UUID.fromString(LEA)), week, java.util.List.of(),
                java.time.Duration.ofMinutes(30), java.time.Duration.ofHours(12), java.time.Duration.ofMinutes(30), java.util.Set.of("10"));
    }

    static List<InstructorDocument> instructors() {
        return Stream.of(
                account(LEA_ACCOUNT, instructor(LEA, "Léa Dubois",
                        "Certified personal trainer for ten years, Léa builds programmes around your goals, from strength to return after an injury.")),
                account(MARCO_ACCOUNT, instructor(MARCO, "Marco Rossi",
                        "Group coach and former athlete, Marco brings energy and precision to HIIT and bootcamp sessions.")))
                .map(i -> of(FRANCOIS, i)).toList();
    }

    static List<VenueDocument> venues() {
        return Stream.of(
                venue(STUDIO, "PT Agency studio", "Rue du Lac 12, 1003 Lausanne",
                        "Ground floor, entrance on the courtyard. Studio A on the left, Studio B at the end of the corridor. Changing rooms and showers on site.",
                        "https://www.openstreetmap.org/search?query=Rue%20du%20Lac%2012%2C%201003%20Lausanne", 46.5172, 6.6291),
                venue(PARC, "Parc de Milan", "Avenue de Milan, 1007 Lausanne",
                        "Meeting point at the fountain near the main entrance. In case of storm, the session moves to the studio.",
                        "https://www.openstreetmap.org/search?query=Parc%20de%20Milan%2C%20Lausanne", 46.5147, 6.6219))
                .map(v -> of(FRANCOIS, v)).toList();
    }

    static List<SessionDocument> sessions(LocalDate today) {
        var all = new ArrayList<SessionDocument>();
        // personal training on day +1: full
        all.add(book(session(1, PERSONAL, "Personal training", today.plusDays(1), "07:00", "08:00", 60, "Studio A", 1, 1),
                1, Booking.Status.DONE));
        // small group on day +1: full, one participant waiting
        all.add(book(session(2, HIIT, "Small group HIIT", today.plusDays(1), "18:00", "19:00", 60, "Studio B", 2, 5),
                1, Booking.Status.DONE, 2, Booking.Status.DONE, 3, Booking.Status.DONE, 4, Booking.Status.DONE,
                5, Booking.Status.DONE, 6, Booking.Status.WAITING));
        // bootcamp on day +2: minimum not reached yet
        all.add(book(session(3, BOOTCAMP, "Bootcamp", today.plusDays(2), "12:15", "13:00", 45, "Parc de Milan", 3, 20),
                2, Booking.Status.PREBOOKED, 3, Booking.Status.PREBOOKED));
        all.getLast().note = "New playlist and a partner challenge at the end.";
        // small group on day +3: confirmed, seats left
        all.add(book(session(4, HIIT, "Small group HIIT", today.plusDays(3), "18:00", "19:00", 60, "Studio B", 2, 5),
                4, Booking.Status.DONE, 5, Booking.Status.DONE, 6, Booking.Status.DONE));
        all.getLast().note = "Focus on core strength this week.";
        all.add(session(5, MOBILITY, "Mobility & stretching", today.plusDays(4), "09:00", "10:00", 60, "Studio A", 3, 12));
        all.add(session(6, PERSONAL, "Personal training", today.plusDays(5), "07:00", "08:00", 60, "Studio A", 1, 1));
        all.add(session(7, BOOTCAMP, "Bootcamp", today.plusDays(6), "10:00", "11:00", 60, "Parc de Milan", 3, 20));
        all.add(session(8, HIIT, "Small group HIIT", today.plusDays(8), "18:00", "19:00", 60, "Studio B", 2, 5));
        all.add(session(9, MOBILITY, "Mobility & stretching", today.plusDays(11), "09:00", "10:00", 60, "Studio A", 3, 12));
        all.add(session(10, BOOTCAMP, "Bootcamp", today.plusDays(13), "10:00", "11:00", 60, "Parc de Milan", 3, 20));
        // already started, for the coach to tell who came: yesterday's small group (one came, one did not, one not
        // told yet, one waiting) and this morning's mobility
        var yesterday = book(session(11, HIIT, "Small group HIIT", today.minusDays(1), "18:00", "19:00", 60, "Studio B", 2, 3),
                1, Booking.Status.DONE, 2, Booking.Status.DONE, 3, Booking.Status.DONE, 4, Booking.Status.WAITING);
        yesterday.bookings.get(0).attendance = Booking.Attendance.ATTENDED;
        yesterday.bookings.get(1).attendance = Booking.Attendance.NO_SHOW;
        all.add(yesterday);
        all.add(book(session(12, MOBILITY, "Mobility & stretching", today, "06:30", "07:30", 60, "Studio A", 2, 12),
                5, Booking.Status.DONE, 6, Booking.Status.DONE));
        // who leads each session and where: personal training with Léa at the studio, group courses with Marco
        all.forEach(s -> {
            s.instructorId = PERSONAL.equals(s.articleId) ? LEA : MARCO;
            s.venueId = BOOTCAMP.equals(s.articleId) ? PARC : STUDIO;
        });
        return all;
    }

    /** A seeded session, its id ending with {@code number}. */
    static SessionDocument session(int number, String article, String title, LocalDate day, String start, String stop,
                                      int minutes, String location, int quotaMin, int quotaMax) {
        return session("00000000-0000-0000-0000-%012d".formatted(number), article, title, day, start, stop, minutes, location, quotaMin, quotaMax);
    }

    public static SessionDocument session(String id, String article, String title, LocalDate day, String start, String stop,
                                             int minutes, String location, int quotaMin, int quotaMax) {
        var s = new SessionDocument();
        s.id = id;
        s.tenantId = FRANCOIS;
        s.articleId = article;
        s.title = title;
        s.day = day;
        s.startTime = LocalTime.parse(start);
        s.stopTime = LocalTime.parse(stop);
        s.durationMinutes = minutes;
        s.location = location;
        s.quotaMin = quotaMin;
        s.quotaMax = quotaMax;
        return s;
    }

    /**
     * Books seeded participants {@code 2000…000n}, with their subscription {@code 3000…000n}: (n, status) pairs, in the
     * order they booked (a minute apart, a day before the session).
     */
    private static SessionDocument book(SessionDocument session, Object... participants) {
        var first = session.day.minusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
        for (int i = 0; i < participants.length; i += 2) {
            var b = new SessionDocument.BookingDocument();
            b.participantId = "20000000-0000-0000-0000-%012d".formatted((int) participants[i]);
            b.subscriptionId = "30000000-0000-0000-0000-%012d".formatted((int) participants[i]);
            b.status = (Booking.Status) participants[i + 1];
            b.bookedAt = first.plusSeconds(60L * (i / 2));
            session.bookings.add(b);
        }
        return session;
    }

    private static InstructorDocument of(String tenant, InstructorDocument instructor) {
        instructor.tenantId = tenant;
        return instructor;
    }

    private static VenueDocument of(String tenant, VenueDocument venue) {
        venue.tenantId = tenant;
        return venue;
    }

    private static InstructorDocument account(String account, InstructorDocument instructor) {
        instructor.account = account;
        return instructor;
    }

    private static InstructorDocument instructor(String id, String name, String bio) {
        var i = new InstructorDocument();
        i.id = id;
        i.name = name;
        i.bio = bio;
        return i;
    }

    private static VenueDocument venue(String id, String name, String address, String accessNotes, String mapUrl,
                                       double latitude, double longitude) {
        var v = new VenueDocument();
        v.id = id;
        v.name = name;
        v.address = address;
        v.accessNotes = accessNotes;
        v.mapUrl = mapUrl;
        v.position = VenueDocument.PositionDocument.of(new ch.obya.pta.booking.domain.vo.Position(latitude, longitude));
        v.country = "CH";
        return v;
    }
}
