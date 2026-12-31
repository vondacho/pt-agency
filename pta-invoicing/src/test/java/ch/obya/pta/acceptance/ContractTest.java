package ch.obya.pta.acceptance;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.testcontainers.Testcontainers;
import org.yaml.snakeyaml.Yaml;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.github.microcks.testcontainers.model.TestRequest;
import io.github.microcks.testcontainers.model.TestRunnerType;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.vertx.mutiny.sqlclient.Pool;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.invoicing.Tenancy;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.Order;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-invoicing answers what its contract (doc/openapi.yaml) and its examples (doc/examples.yaml) say, so that Microcks,
 * playing it for the customers' site, tells the truth. What the examples buy, Microcks plays too, and Stripe.
 */
@QuarkusTest
@QuarkusTestResource(value = MicrocksResource.class, restrictToAnnotatedClass = true)
class ContractTest {

    static final String API = "Invoicing API";
    static final String VERSION = "1.0.0";
    static final Path EXAMPLES = Path.of("doc/examples.yaml");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final MicrocksContainer MICROCKS = MicrocksResource.MICROCKS;

    static final UUID BOB = UUID.fromString("20000000-0000-0000-0000-00000000000b");

    @TestHTTPResource
    URI service;
    @Inject
    OrderRepository orders;
    @Inject
    Tenants tenants;

    @BeforeAll
    static void start() throws Exception {
        MICROCKS.importAsMainArtifact(Path.of("doc/openapi.json").toFile());
        MICROCKS.importAsSecondaryArtifact(examplesOfToday());
        MICROCKS.importAsSecondaryArtifact(Path.of("doc/metadata.yaml").toFile());
    }

    /** What Bob, Alice, Julien and Hugo paid for. */
    @BeforeEach
    void orders() {
        order(1, World.CARD, "10-session group card", 22000, Order.Status.ACTIVATED);
        order(2, "50000000-0000-0000-0000-000000000003", "Monthly group pass", 13900, Order.Status.REFUNDED);
        order(3, World.PERSONAL_TRAINING, "Personal training", 7000, Order.Status.ACTIVATED);
        order(7, "0a", World.CARD, "10-session group card", 22000, Order.Status.ACTIVATED);
        order(8, "02", World.CARD, "10-session group card", 22000, Order.Status.ACTIVATED);
        october("0d000000-0000-0000-0000-0000000000a1", Tenancy.FABIEN, World.CARD, 22000, "chf", Order.Status.ACTIVATED);
        october("0d000000-0000-0000-0000-0000000000a2", Tenancy.FABIEN, "50000000-0000-0000-0000-000000000003", 13900, "chf", Order.Status.REFUNDED);
        october("0d000000-0000-0000-0000-0000000000a3", Tenancy.LUCIA, "50000000-0000-0000-0000-000000000003", 5000, "eur", Order.Status.ACTIVATED);
        received(5, UUID.fromString("20000000-0000-0000-0000-00000000000a"), World.CARD, "10-session group card", 22000, Order.Status.ACTIVATED);
        received(4, UUID.fromString("20000000-0000-0000-0000-000000000001"), World.PERSONAL_TRAINING, "Personal training", 9000, Order.Status.REFUNDED);
        received(3, UUID.fromString("20000000-0000-0000-0000-00000000000a"), "50000000-0000-0000-0000-000000000003", "Monthly group pass", 13900, Order.Status.PAID);
        received(2, Order.businessAsCustomer("lucia-nunez"), World.VIDEO_COURSE, "Mobility at home, on video", 4900, Order.Status.ACTIVATED);
        received(1, Order.accountAsCustomer("c0000000-0000-0000-0000-000000000012"), World.CARD, "10-session group card", 22000, Order.Status.ACTIVATED);
        order(9, "0c", "60000000-0000-0000-0000-000000000004", "Mobility at home, on video", 4900, Order.Status.ACTIVATED);
        bottle();
    }

    /** Alice paid for it, and has not come for it yet. */
    private void bottle() {
        var id = UUID.fromString("0d000000-0000-0000-0000-00000000000e");
        var then = Instant.parse("2026-12-15T10:00:00Z");
        var order = new Order(id, UUID.fromString("20000000-0000-0000-0000-00000000000a"), UUID.fromString("60000000-0000-0000-0000-000000000005"), "Steel bottle", 2400, "chf",
                LocalDate.of(2026, 12, 15), then, Order.Status.ACTIVATED, "cs_" + id, null, then, then, 0, null);
        order.product(true, null);
        tenants.run(TenantId.of(Tenancy.FABIEN), () -> orders.findOne(id)
                .flatMap(there -> there == null ? orders.save(order) : orders.save(there))).await().atMost(Duration.ofSeconds(10));
    }

    /** Paid on that day of December 2026: by a client (refunded, or about to be), by another business, by Dana for a gift. */
    private void received(int day, UUID payer, String article, String name, long amount, Order.Status status) {
        var id = UUID.fromString("0d000000-0000-0000-0000-0000000000d" + day);
        var then = Instant.parse("2026-12-0%dT09:30:00Z".formatted(day));
        var order = new Order(id, payer, UUID.fromString(article), name, amount, "chf", LocalDate.of(2026, 12, day), then, status, "cs_" + id, null, then,
                status == Order.Status.PAID ? null : then, 0, null);
        switch (day) {
            case 4 -> order.appointment(UUID.fromString("ec000000-0000-0000-0000-0000000000d4"), "GYM", Instant.parse("2026-12-04T15:00:00Z"));
            case 3 -> order.waiting(true, false);
            case 2 -> order.licence("lucia-nunez").digital(true);
            case 1 -> order.gift(UUID.fromString("0e000000-0000-0000-0000-0000000000d1"), null);
            default -> { }
        }
        tenants.run(TenantId.of(Tenancy.FABIEN), () -> orders.findOne(id)
                .flatMap(there -> there == null ? orders.save(order) : orders.save(there))).await().atMost(Duration.ofSeconds(10));
    }

    /** Paid in October 2026, one percent of it the platform's. */
    private void october(String order, String business, String article, long amount, String currency, Order.Status status) {
        var id = UUID.fromString(order);
        var then = Instant.parse("2026-10-15T10:00:00Z");
        var paid = new Order(id, UUID.fromString("20000000-0000-0000-0000-0000000000d0"), UUID.fromString(article), "Paid in October", amount, currency,
                LocalDate.of(2026, 10, 15), then, status, "cs_" + id, null, then, status == Order.Status.ACTIVATED ? then : null, 0, null);
        paid.payTo("acct_" + business, amount / 100);
        tenants.run(TenantId.of(business), () -> orders.findOne(id).flatMap(there -> there == null ? orders.save(paid) : orders.save(there)))
                .await().atMost(Duration.ofSeconds(10));
    }

    private void order(int n, String article, String name, long amount, Order.Status status) {
        order(n, "0b", article, name, amount, status);
    }

    private void order(int n, String client, String article, String name, long amount, Order.Status status) {
        var id = UUID.fromString("0d000000-0000-0000-0000-00000000000" + n);
        var now = switch (n) {
            case 1 -> Instant.parse("2026-12-10T08:00:00Z");
            case 2 -> Instant.parse("2026-12-08T17:30:00Z");
            case 3 -> Instant.parse("2026-12-12T12:00:00Z");
            case 9 -> Instant.parse("2026-12-01T10:00:00Z");
            default -> Instant.now();
        };
        var order = new Order(id, UUID.fromString("20000000-0000-0000-0000-0000000000" + client), UUID.fromString(article), name, amount, "chf", LocalDate.now(), now, status, "cs_" + id, null, now,
                status == Order.Status.ACTIVATED ? now : null, 0, null);
        if (n == 3) order.appointment(UUID.fromString("ec000000-0000-0000-0000-000000000006"), "REMOTE", null);
        if (n == 7) order.gift(UUID.fromString("0e000000-0000-0000-0000-000000000005"), null);
        if (n == 8) order.gift(UUID.fromString("0e000000-0000-0000-0000-000000000008"), null);
        if (n == 9) order.digital(true);
        tenants.run(TenantId.of(Tenancy.FABIEN), () -> orders.findOne(id)
                .flatMap(there -> there == null ? orders.save(order) : orders.save(there))).await().atMost(Duration.ofSeconds(10));
    }

    @Inject
    Pool pool;

    /** Marco paid for a card, and perhaps for another: until then, it can be paid. */
    private void marco(boolean paidAnother) {
        var payer = Order.accountAsCustomer("c0000000-0000-0000-0000-000000000002");
        pool.query("DELETE FROM invoicing.orders WHERE data->>'customerId' = '" + payer + "'").execute().await().atMost(Duration.ofSeconds(10));
        for (var n : paidAnother ? List.of("b", "c") : List.of("c")) {
            var id = UUID.fromString("0d000000-0000-0000-0000-00000000000" + n);
            var now = Instant.now();
            var order = new Order(id, payer, UUID.fromString(World.CARD), "10-session group card", 22000, "chf", LocalDate.now(), now, Order.Status.ACTIVATED,
                    "cs_" + id, null, now, now, 0, null);
            order.gift(UUID.fromString("0e000000-0000-0000-0000-00000000000" + n), null);
            tenants.run(TenantId.of(Tenancy.FABIEN), () -> orders.save(order)).await().atMost(Duration.ofSeconds(10));
        }
    }

    /** Microcks sends each example's request to the service and checks its answer against the contract. */
    @TestFactory
    Stream<DynamicTest> answers_follow_the_contract() {
        return operations().keySet().stream().map(operation -> DynamicTest.dynamicTest(operation, () -> {
            marco(operation.startsWith("GET"));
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
                    marco(operation.getKey().startsWith("GET"));
                    // other tests connect Lucia to the payment provider
                    if (example.getKey().equals("Lucia is not paid online yet")) pool.query("DELETE FROM invoicing.merchant WHERE tenant_id = 'lucia-nunez'").execute().await().atMost(Duration.ofSeconds(10));
                    if (example.getKey().equals("Marco paid for another")) call(played(), "GET /orders/{id}", operations().get("GET /orders/{id}").get("Marco's gift is paid and on its way"));
                    if (example.getKey().equals("Bob paid for a card, a pass and a training")) call(played(), "POST /checkouts",
                            operations().get("POST /checkouts").get("Bob goes to pay for the group card"));
                    var mock = call(played(), operation.getKey(), example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation.getKey(), example.getValue());
                    assertThat(real.statusCode()).as(real.asString()).isEqualTo(mock.statusCode());
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    if (operation.getKey().startsWith("POST")) {
                        // each order has its own
                        for (var own : List.of("id", "checkoutUrl")) {
                            assertThat(answered.get(own).asString()).isNotBlank();
                            assertThat(((ObjectNode) said).remove(own).asString()).isNotBlank();
                        }
                    }
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                })));
    }

    /** The page Microcks sends Bob to knows where he goes next, his order named. */
    @TestFactory
    Stream<DynamicTest> the_page_to_pay_on_tells_where_to_go_next() {
        return Stream.of("POST /checkouts", "POST /checkouts/appointments", "POST /checkouts/gifts").map(operation -> DynamicTest.dynamicTest(operation, () -> {
            var opened = call(played(), operation, operations().get(operation).values().iterator().next()).jsonPath();
            assertThat(opened.getString("checkoutUrl")).isEqualTo("http://payment.test/pay?success=http%3A%2F%2Fshop.test%2Fshop%2Fpayment%3Forder%3D"
                    + opened.getString("id") + "&cancel=http%3A%2F%2Fshop.test%2F" + (operation.endsWith("gifts") ? "%3Fgift%3Dunpaid" : "shop%3Fpayment%3Dcancelled"));
        }));
    }

    private static String played() {
        return MICROCKS.getRestMockEndpoint(API, VERSION);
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

    /** The examples, the days asked for written out: Microcks fills in {@code {{now(…)}}} in answers only. */
    private static java.io.File examplesOfToday() throws IOException {
        return Files.writeString(Files.createDirectories(Path.of("target", "microcks")).resolve("own-examples.yaml"), examples()).toFile();
    }

    private static String examples() throws IOException {
        return Files.readString(EXAMPLES)
                .replaceAll("(?m)^( +body: \\{ customer: .*)\\{\\{now\\(yyyy-MM-dd\\)}}", "$1" + LocalDate.now())
                .replaceAll("(?m)^( +body: \\{ customer: .*)\\{\\{now\\(yyyy-MM-dd,7d\\)}}", "$1" + LocalDate.now().plusDays(7));
    }

    /** Whether {@code answer} has every value of {@code example}: an example may leave some out; in a list, in any order. */
    private static boolean holds(JsonNode answer, JsonNode example) {
        if (answer == null) return false;
        if (example.isObject()) return example.properties().stream().allMatch(p -> holds(answer.get(p.getKey()), p.getValue()));
        if (example.isArray()) return answer.isArray() && (!example.isEmpty() || answer.isEmpty())
                && example.valueStream().allMatch(e -> answer.valueStream().anyMatch(a -> holds(a, e)));
        return example.isNumber() ? answer.isNumber() && answer.doubleValue() == example.doubleValue() : answer.equals(example);
    }

    private record Example(Map<String, String> parameters, Map<String, String> headers, Object body) {
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Example>> operations() {
        try {
            var file = (Map<String, Object>) new Yaml().load(examples());
            var all = new LinkedHashMap<String, Map<String, Example>>();
            ((Map<String, Map<String, Map<String, Object>>>) file.get("operations")).forEach((operation, examples) -> {
                var read = new LinkedHashMap<String, Example>();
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
