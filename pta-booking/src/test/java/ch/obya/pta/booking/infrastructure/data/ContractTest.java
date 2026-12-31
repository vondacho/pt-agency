package ch.obya.pta.booking.infrastructure.data;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.testcontainers.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.yaml.snakeyaml.Yaml;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.github.microcks.testcontainers.model.TestRequest;
import io.github.microcks.testcontainers.model.TestRunnerType;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Multi;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.OpeningHours;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-booking answers what its contract (doc/openapi.yaml) and its examples (doc/examples.yaml) say, so that Microcks,
 * playing it in the other modules' tests, tells them the truth.
 */
@QuarkusTest
class ContractTest {

    static final String API = "Booking API";
    static final String VERSION = "1.0.0";
    static final Path EXAMPLES = Path.of("doc/examples.yaml");
    static final JsonMapper JSON = JsonMapper.builder().build();

    static final MicrocksContainer MICROCKS = new MicrocksContainer(DockerImageName.parse("microcks/microcks-uber:1.13.2")
            .asCompatibleSubstituteFor("quay.io/microcks/microcks-uber"));

    @TestHTTPResource
    URI service;

    @Inject
    SeedWriter seeds;
    @Inject
    SessionRepository repository;
    @Inject
    Tenants tenants;
    @Inject
    AvailabilityRepository availabilities;
    @Inject
    InstructorRepository instructors;

    @BeforeAll
    static void start() throws Exception {
        MICROCKS.withAccessToHost(true).start();
        MICROCKS.importAsMainArtifact(Path.of("doc/openapi.json").toFile());
        MICROCKS.importAsSecondaryArtifact(Files.writeString(Files.createDirectories(Path.of("target", "microcks")).resolve("examples.yaml"), examples()).toFile());
        var metadata = Path.of("doc/metadata.yaml");
        if (Files.exists(metadata)) MICROCKS.importAsSecondaryArtifact(metadata.toFile());
    }

    @AfterAll
    static void stop() {
        MICROCKS.stop();
    }

    /** Microcks sends each example's request to the service and checks its answer against the contract. */
    @TestFactory
    Stream<DynamicTest> answers_follow_the_contract() {
        return operations().keySet().stream().map(operation -> DynamicTest.dynamicTest(operation, () -> {
            plan();
            operations().get(operation).keySet().forEach(example -> before(example).forEach(step -> step.ask(real())));
            Testcontainers.exposeHostPorts(service.getPort());
            var result = MICROCKS.testEndpoint(new TestRequest.Builder()
                    .serviceId(API + ":" + VERSION)
                    .runnerType(TestRunnerType.OPEN_API_SCHEMA.name())
                    .testEndpoint("http://host.testcontainers.internal:" + service.getPort())
                    .filteredOperations(List.of(operation))
                    .timeout(Duration.ofSeconds(10)).build());
            assertThat(result.isSuccess()).as(() -> JSON.writeValueAsString(result.getTestCaseResults())).isTrue();
        }));
    }

    /** The service's own answer holds all that the example says. */
    @TestFactory
    Stream<DynamicTest> examples_are_what_the_service_answers() {
        return operations().entrySet().stream().flatMap(operation -> operation.getValue().entrySet().stream()
                .map(example -> DynamicTest.dynamicTest(example.getKey(), () -> {
                    plan();
                    var cancelled = cancelledIn(example.getKey());
                    if (example.getKey().equals("The slot is not held for Bob any more")) givenUpInMicrocks(id(7));
                    before(example.getKey()).forEach(step -> {
                        step.ask(real());
                        step.ask(played());
                    });
                    var mock = call(played(), operation.getKey(), example.getValue());
                    var real = call(real(), operation.getKey(), example.getValue());
                    forgetInMicrocks();
                    assertThat(real.statusCode()).as("%s: answered %s, played %s", example.getKey(), real.asString(), mock.asString()).isEqualTo(mock.statusCode());
                    if (mock.statusCode() == 204) return;
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    if (mock.statusCode() == 201 && operation.getKey().startsWith("POST /appointments")) {
                        // each training has its own
                        for (var own : List.of("id", "meetingUrl")) {
                            assertThat(answered.get(own)).isNotNull();
                            ((ObjectNode) said).remove(own);
                        }
                    }
                    // its own id
                    if (operation.getKey().equals("POST /equipment-reports")) assertThat(((ObjectNode) said).remove("id")).isNotNull();
                    if (example.getKey().equals("Marco leads nothing that day")) assertThat(answered).isEmpty();
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                    // what it leaves out because it was cancelled is not there either
                    assertThat(real.asString()).doesNotContain(cancelled);
                })));
    }

    /** The planning the examples are about, whatever was cancelled in it before. */
    private void plan() {
        var today = LocalDate.now();
        var sessions = new ArrayList<>(List.of(
                booked(session(1, DevSeed.BOOTCAMP, "Bootcamp", today, "21:00", "22:00", "City park", 20), DevSeed.PARC, ALICE, NORA),
                booked(session(2, DevSeed.MOBILITY, "Mobility & stretching", today, "19:00", "20:00", "Studio A", 12), DevSeed.STUDIO, NORA),
                booked(session(3, DevSeed.HIIT, "Small group HIIT", today, "20:00", "21:00", "Studio B", 5), DevSeed.STUDIO, ALICE),
                booked(session(4, DevSeed.HIIT, "Small group HIIT", today.plusWeeks(1), "20:00", "21:00", "Studio B", 5), DevSeed.STUDIO, ALICE),
                booked(session(5, DevSeed.HIIT, "Small group HIIT", today.plusWeeks(2), "20:00", "21:00", "Studio B", 5), DevSeed.STUDIO, ALICE)));
        var held = booked(session(6, DevSeed.PERSONAL, "Personal training", today.plusWeeks(1), "08:00", "09:00", "Online", 1), null);
        held.format = Format.REMOTE;
        held.people = 1;
        held.heldFor = BOB;
        held.heldUntil = today.plusWeeks(1).atTime(9, 15).toInstant(java.time.ZoneOffset.UTC);
        sessions.add(held);
        // Nora's, whose coach left, and Alice's, with a friend
        var home = booked(session(22, DevSeed.PERSONAL, "Personal training", today.plusWeeks(1), "09:00", "10:00", "Rue du Lac 3, 1003", 1), null, NORA);
        home.format = Format.HOME;
        home.people = 1;
        home.instructorId = null;
        sessions.add(home);
        var gym = booked(session(23, DevSeed.PERSONAL, "Personal training", today.plusWeeks(1), "14:00", "15:00", "Operhythm studio", 1), DevSeed.STUDIO, ALICE);
        gym.format = Format.GYM;
        gym.people = 2;
        sessions.add(gym);
        sessions.add(booked(session(8, DevSeed.BOOTCAMP, "Bootcamp", today.plusWeeks(1), "18:00", "19:00", "City park", 20), DevSeed.PARC, NORA));
        sessions.add(booked(session(9, DevSeed.MOBILITY, "Mobility & stretching", today.plusWeeks(1), "12:00", "13:00", "Studio A", 1), DevSeed.STUDIO, NORA));
        // a small group HIIT can be given up until 12 hours before
        var soon = LocalDateTime.now().plusHours(6);
        sessions.add(booked(DevSeed.session(id(10), DevSeed.HIIT, "Small group HIIT", soon.toLocalDate(), "%02d:00".formatted(soon.getHour()),
                "%02d:45".formatted(soon.getHour()), 45, "Studio B", 1, 5), DevSeed.STUDIO, JULIEN));
        // Emil's two, one too late to give up
        sessions.add(booked(DevSeed.session(id(19), DevSeed.HIIT, "Small group HIIT", soon.toLocalDate(), "%02d:00".formatted(soon.getHour()),
                "%02d:45".formatted(soon.getHour()), 45, "Studio B", 1, 5), DevSeed.STUDIO, EMIL));
        sessions.add(booked(session(20, DevSeed.HIIT, "Small group HIIT", today.plusDays(60), "20:00", "21:00", "Studio B", 5), DevSeed.STUDIO, EMIL));
        // Alice came, weeks ago
        var past = booked(session(31, DevSeed.BOOTCAMP, "Bootcamp", LocalDate.of(2026, 11, 12), "18:00", "19:00", "City park", 20), DevSeed.PARC, ALICE);
        past.bookings.getFirst().bookedAt = Instant.parse("2026-11-02T10:00:00Z");
        past.bookings.getFirst().attendance = Booking.Attendance.ATTENDED;
        sessions.add(past);
        coached(today).forEach(sessions::add);
        sessions.subList(2, 5).forEach(s -> s.seriesId = "e5000000-0000-0000-0000-000000000001");
        seeds.sessions(sessions).await().indefinitely();
        hours();
        freeAfternoon();
        team();
    }

    /** Léa, Marco, Sofia, and Tom who has no account; whoever else an example engaged is gone. */
    private void team() {
        tenants.run(TenantId.of(DevSeed.FABIEN), () -> instructors.members()
                .flatMap(all -> Multi.createFrom().iterable(all).filter(m -> !List.of(DevSeed.LEA, DevSeed.MARCO).contains(m.instructor().id().id().toString()))
                        .onItem().transformToUniAndConcatenate(m -> instructors.remove(m.instructor().id())).collect().last())
                .flatMap(x -> instructors.save(new Instructor(new InstructorId(UUID.fromString(SOFIA)), "Sofia Weber", null), "c0000000-0000-0000-0000-000000000007"))
                .flatMap(x -> instructors.save(new Instructor(new InstructorId(UUID.fromString(TOM)), "Tom Frei", null), null))).await().indefinitely();
    }

    /** What the coaches lead: Marco yesterday, tomorrow and the day after; Léa today, for Fabien and for Lucia. */
    private static List<SessionDocument> coached(LocalDate today) {
        var yesterday = waiting(booked(session(11, DevSeed.HIIT, "Small group HIIT", today.minusDays(1), "18:00", "19:00", "Studio B", 2), DevSeed.STUDIO, ALICE, BOB, CARLA));
        var tomorrow = waiting(booked(session(12, DevSeed.MOBILITY, "Mobility & stretching", today.plusDays(1), "18:00", "19:00", "Studio A", 2), DevSeed.STUDIO, ALICE, BOB, CARLA));
        var online = booked(session(13, DevSeed.PERSONAL, "Personal training", today.plusDays(1), "08:00", "09:00", "Online", 1), null, CARLA);
        online.format = Format.REMOTE;
        online.people = 1;
        var bootcamp = booked(DevSeed.session(id(14), DevSeed.BOOTCAMP, "Bootcamp", today.plusDays(2), "12:15", "13:00", 45, "City park", 3, 20), DevSeed.PARC, HUGO);
        bootcamp.bookings.getFirst().status = Booking.Status.PREBOOKED;
        var lea = booked(session(15, DevSeed.MOBILITY, "Mobility & stretching", today, "09:00", "10:00", "Studio A", 12), DevSeed.STUDIO);
        lea.instructorId = DevSeed.LEA;
        var zumba = booked(session(16, DevSeed.ZUMBA_GOLD, "Zumba Gold", today, "10:00", "11:00", "Salle de danse", 15), DevSeed.LUCIA_STUDIO);
        zumba.instructorId = DevSeed.LUCIA_LEA;
        zumba.tenantId = DevSeed.LUCIA;
        // what Sofia has to leave to someone else, far enough not to be in the others' way
        var one = booked(session(17, DevSeed.MOBILITY, "Mobility & stretching", today.plusDays(24), "18:00", "19:00", "Studio A", 12), DevSeed.STUDIO);
        var two = booked(session(18, DevSeed.MOBILITY, "Mobility & stretching", today.plusDays(31), "18:00", "19:00", "Studio A", 12), DevSeed.STUDIO);
        one.instructorId = two.instructorId = SOFIA;
        return List.of(yesterday, tomorrow, online, bootcamp, lea, zumba, one, two);
    }

    /** The last one waits for a seat. */
    private static SessionDocument waiting(SessionDocument session) {
        session.bookings.getLast().status = Booking.Status.WAITING;
        return session;
    }

    /** Marco takes appointments for these tests only; Léa's are as before. */
    private void hours() {
        tenants.run(TenantId.of(DevSeed.FABIEN), () -> availabilities.save(DevSeed.availability())).await().indefinitely();
        marco(List.of(new OpeningHours(DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(12, 0), null)), Set.of());
    }

    private void marco(List<OpeningHours> week, Set<String> homeAreas) {
        tenants.run(TenantId.of(DevSeed.FABIEN), () -> availabilities.save(new Availability(new InstructorId(UUID.fromString(DevSeed.MARCO)), week,
                List.of(), Duration.ZERO, Duration.ZERO, Duration.ofMinutes(20), homeAreas))).await().indefinitely();
    }

    /** The other tests count the sessions of the same business. */
    @AfterEach
    void unplan() {
        hours();
        team();
        tenants.run(TenantId.of(DevSeed.FABIEN), () -> instructors.remove(new InstructorId(UUID.fromString(TOM)))
                .flatMap(x -> instructors.remove(new InstructorId(UUID.fromString(SOFIA))))).await().indefinitely();
        new Step("PUT", "/instructors/" + DevSeed.MARCO + "/ratings", "{\"scores\":{}}").ask(real());
        // no hours, and no home visits either
        marco(List.of(), Set.of("nowhere"));
        tenants.run(TenantId.of(DevSeed.LUCIA), () -> repository.remove(new SessionId(UUID.fromString(id(16))))).await().indefinitely();
        tenants.run(TenantId.of(DevSeed.FABIEN), () -> Multi.createFrom().range(1, 24)
                .onItem().transformToUniAndConcatenate(n -> repository.remove(new SessionId(UUID.fromString(id(n))))).collect().last())
                .await().indefinitely();
        freeAfternoon();
    }

    /** Nothing is booked with Léa on the day of the trainings. */
    private void freeAfternoon() {
        tenants.run(TenantId.of(DevSeed.FABIEN), () -> repository.findInAgendaOf(new InstructorId(UUID.fromString(DevSeed.LEA)), trainings(), trainings())
                .flatMap(all -> Multi.createFrom().iterable(all).filter(Session::isAppointment)
                        .onItem().transformToUniAndConcatenate(s -> repository.remove(s.id())).collect().last())).await().indefinitely();
    }

    /** The day of the trainings: the same day next week, or the Friday before a weekend. */
    private static LocalDate trainings() {
        var day = LocalDate.now().plusWeeks(1);
        return day.minusDays(Math.max(0, day.getDayOfWeek().getValue() - 5));
    }

    /** What is asked before an example, from pta-booking and from Microcks playing it. */
    private record Step(String method, String path, String body) {
        void ask(String base) {
            var request = RestAssured.given().header("X-PTA-Tenant", DevSeed.FABIEN);
            if (body != null) request.contentType("application/json").body(body);
            request.request(method, base + path);
        }
    }

    private static List<Step> before(String example) {
        return switch (example) {
            case "Next week, Alice booked on the Bootcamp too", "Next week's Bootcamp, booked by Alice", "Alice's next sessions, with the Bootcamp",
                    "Alice gives up the Bootcamp" -> List.of(new Step("POST", seat(8, ALICE), null));
            case "Next week, Hugo booked on the Bootcamp", "Next week's Bootcamp, booked by Hugo", "Hugo's next session",
                    "Hugo's free session pays for the Bootcamp" -> List.of(new Step("POST", seat(8, HUGO), null));
            case "Next week, Alice waiting for a seat", "Next week's Mobility is full, Alice waiting",
                    "Alice's next sessions, with the one she waits for" -> List.of(new Step("POST", seat(9, ALICE), null));
            case "Next week, Alice's HIIT given up", "Next week's HIIT, given up by Alice", "Alice's next sessions, without next week's HIIT",
                    "Alice books the HIIT again" -> List.of(new Step("DELETE", seat(4, ALICE), null));
            case "Three o'clock is taken" -> List.of(new Step("POST", "/appointments/holds", training(15, BOB)));
            case "Four o'clock is taken" -> List.of(new Step("POST", "/appointments/holds", training(16, BOB)));
            // Microcks finds it taken when Alice asks for it, whoever took it
            case "Five o'clock is taken" -> List.of(new Step("POST", "/appointments", training(17, NORA)), new Step("POST", "/appointments", training(17, ALICE)));
            case "Marco leads the Bootcamp well" -> List.of(new Step("PUT", "/instructors/" + DevSeed.MARCO + "/ratings",
                    JSON.writeValueAsString(Map.of("scores", Map.of(DevSeed.BOOTCAMP, 4)))));
            case "Nina is there too" -> List.of(new Step("POST", "/instructors", engaged("Nina Keller", "09", null)));
            case "Lucia is there too" -> List.of(new Step("POST", "/instructors", engaged("Lucia Núñez", "03", null)));
            case "Tom has an account" -> List.of(new Step("POST", "/instructors", engaged("Tom Frei", "08", TOM)));
            case "Sofia has left" -> List.of(new Step("POST", "/instructors/" + SOFIA + "/departure", null));
            case "Next week, for the business, Nora's training led by Marco", "Nora's training at home, led by Marco" -> List.of(new Step("PUT",
                    "/sessions/" + id(22) + "/instructor", "{\"instructorId\":\"" + DevSeed.MARCO + "\"}"));
            case "Somebody took five o'clock meanwhile" -> List.of(new Step("POST", "/appointments", training(17, NORA)));
            default -> List.of();
        };
    }

    private static String engaged(String name, String account, String instructor) {
        var input = new HashMap<>(Map.of("name", name, "account", "c0000000-0000-0000-0000-0000000000" + account));
        if (instructor != null) input.put("instructor", instructor);
        return JSON.writeValueAsString(input);
    }

    private static String seat(int session, String participant) {
        return "/sessions/" + id(session) + "/bookings/" + participant;
    }

    private static String training(int hour, String participant) {
        return JSON.writeValueAsString(Map.of("article", DevSeed.PERSONAL, "format", "REMOTE", "start", trainings() + "T" + hour + ":00:00", "participant", participant));
    }

    /** Microcks remembers what the clients did: the next example starts anew, as pta-booking does with its plan. */
    private static void forgetInMicrocks() {
        new Step("POST", "/instructors", engaged("Léa Dubois", "01", null)).ask(played());
        for (var participant : List.of(ALICE, HUGO, NORA)) new Step("DELETE", seat(8, participant), null).ask(played());
        new Step("DELETE", "/appointments/" + id(99) + "/hold?participant=" + BOB, null).ask(played());
    }

    private String real() {
        return service.toString().replaceAll("/$", "");
    }

    private static String played() {
        return MICROCKS.getRestMockEndpoint(API, VERSION);
    }

    /** Cancels, in pta-booking and in Microcks, what the example says was; the sessions then gone. */
    private String[] cancelledIn(String example) {
        var cancelled = example.endsWith("tonight's Bootcamp cancelled") ? List.of(id(1))
                : example.endsWith("the rest of the series cancelled") ? List.of(id(4), id(5)) : List.<String>of();
        if (cancelled.isEmpty()) return new String[] {"nothing was cancelled"};
        for (var base : List.of(MICROCKS.getRestMockEndpoint(API, VERSION), service.toString().replaceAll("/$", ""))) {
            RestAssured.given().header("X-PTA-Tenant", DevSeed.FABIEN).queryParam("following", cancelled.size() > 1)
                    .delete(base + "/sessions/" + cancelled.getFirst()).then().statusCode(204);
        }
        return cancelled.toArray(String[]::new);
    }

    /** pta-booking never planned the slot; for Microcks, any slot is held until given up. */
    private static void givenUpInMicrocks(String slot) {
        RestAssured.given().header("X-PTA-Tenant", DevSeed.FABIEN).queryParam("participant", BOB)
                .delete(MICROCKS.getRestMockEndpoint(API, VERSION) + "/appointments/" + slot + "/hold").then().statusCode(204);
    }

    private static final String TOM = "60000000-0000-0000-0000-000000000009";
    private static final String SOFIA = "60000000-0000-0000-0000-000000000008";
    private static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    private static final String BOB = "20000000-0000-0000-0000-00000000000b";
    private static final String CARLA = "20000000-0000-0000-0000-00000000000d";
    private static final String HUGO = "20000000-0000-0000-0000-00000000000c";
    private static final String JULIEN = "20000000-0000-0000-0000-000000000002";
    private static final String EMIL = "20000000-0000-0000-0000-000000000010";
    private static final String NORA = "20000000-0000-0000-0000-000000000001";

    private static String id(int number) {
        return "ec000000-0000-0000-0000-%012d".formatted(number);
    }

    private static SessionDocument session(int number, String article, String title, LocalDate day, String start, String stop, String place, int seats) {
        return DevSeed.session(id(number), article, title, day, start, stop, 60, place, 1, seats);
    }

    private static SessionDocument booked(SessionDocument session, String venue, String... participants) {
        session.instructorId = DevSeed.MARCO;
        session.venueId = venue;
        for (var participant : participants) {
            var booking = new SessionDocument.BookingDocument();
            booking.participantId = participant;
            booking.status = Booking.Status.DONE;
            booking.bookedAt = Instant.now();
            session.bookings.add(booking);
        }
        return session;
    }

    private static Response call(String base, String operation, Example example) {
        var method = operation.substring(0, operation.indexOf(' '));
        var path = operation.substring(operation.indexOf(' ') + 1);
        var query = new HashMap<String, String>();
        for (var p : example.parameters().entrySet()) {
            if (path.contains("{" + p.getKey() + "}")) path = path.replace("{" + p.getKey() + "}", p.getValue());
            else query.put(p.getKey(), p.getValue());
        }
        var request = RestAssured.given().headers(example.headers()).queryParams(query);
        if (example.body() != null) request.contentType("application/json").body(JSON.writeValueAsString(example.body()));
        return request.request(method, base + path);
    }

    /** The examples, the days they ask for written out: Microcks fills in {@code {{now(…)}}} in answers only. */
    private static String examples() throws IOException {
        return Pattern.compile("(?m)^( +(?:from|to): )'\\{\\{now\\(yyyy-MM-dd(?:,(-?\\d+)([dH]))?\\)}}'$").matcher(Files.readString(EXAMPLES))
                .replaceAll(day -> {
                    var in = day.group(2) == null ? 0 : Long.parseLong(day.group(2));
                    return day.group(1) + "'" + ("H".equals(day.group(3)) ? LocalDateTime.now().plusHours(in).toLocalDate() : LocalDate.now().plusDays(in)) + "'";
                })
                // the day a session moves to
                .transform(s -> Pattern.compile("(?m)^( +body: \\{ title: .*)\\{\\{now\\(yyyy-MM-dd,7d\\)}}").matcher(s).replaceAll("$1" + LocalDate.now().plusWeeks(1)))
                // the day a training is asked for
                .replaceAll("(?m)^( +body: \\{ article: .*)\\{\\{day}}", "$1" + trainings());
    }

    /** Whether {@code answer} has every value of {@code example}: an example may leave some out; in a list, in any order. */
    private static boolean holds(JsonNode answer, JsonNode example) {
        if (answer == null) return false;
        if (example.isObject()) return example.properties().stream().allMatch(p -> holds(answer.get(p.getKey()), p.getValue()));
        if (example.isArray()) return answer.isArray() && example.valueStream().allMatch(e -> answer.valueStream().anyMatch(a -> holds(a, e)));
        return example.isNumber() ? answer.isNumber() && answer.doubleValue() == example.doubleValue() : answer.equals(example);
    }

    private record Example(Map<String, String> parameters, Map<String, String> headers, Object body) {
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Example>> operations() {
        try {
            var file = (Map<String, Object>) new Yaml().load(examples());
            var all = new java.util.LinkedHashMap<String, Map<String, Example>>();
            ((Map<String, Map<String, Map<String, Object>>>) file.get("operations")).forEach((operation, examples) -> {
                var read = new java.util.LinkedHashMap<String, Example>();
                examples.forEach((name, example) -> {
                    var request = (Map<String, Map<String, String>>) example.get("request");
                    read.put(name, new Example(request.getOrDefault("parameters", Map.of()), request.getOrDefault("headers", Map.of()),
                            request.get("body")));
                });
                all.put(operation, read);
            });
            return all;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
