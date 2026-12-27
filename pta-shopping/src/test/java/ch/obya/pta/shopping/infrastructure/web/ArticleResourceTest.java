package ch.obya.pta.shopping.infrastructure.web;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

import static ch.obya.pta.shopping.Tenancy.LUISA;
import static ch.obya.pta.shopping.Tenancy.FRANCOIS;
import static ch.obya.pta.shopping.Tenancy.as;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.nullValue;

/**
 * Runs against the seeded articles (DevSeed), as François.
 */
@TestHTTPEndpoint(ArticleResource.class)
@QuarkusTest
class ArticleResourceTest {

    static final String PERSONAL_TRAINING = "10000000-0000-0000-0000-000000000001";
    static final String SMALL_GROUP_HIIT = "10000000-0000-0000-0000-000000000002";
    static final String UNLIMITED_PASS = "50000000-0000-0000-0000-000000000001";
    static final String PT_10X = "50000000-0000-0000-0000-000000000002";

    @Test
    void personal_training_should_be_accessible_with_its_passes_and_its_trial() {
        as(FRANCOIS).when().get("/{id}/subscriptions", PERSONAL_TRAINING)
                .then().statusCode(200)
                .body("id", containsInAnyOrder(UNLIMITED_PASS, PT_10X, "50000000-0000-0000-0000-000000000007"));
    }

    @Test
    void group_course_should_be_accessible_with_group_passes_but_not_personal_training_ones() {
        // eligibility ignores whether an article is still on sale: a summer pass bought earlier still opens courses
        as(FRANCOIS).when().get("/{id}/subscriptions", SMALL_GROUP_HIIT)
                .then().statusCode(200)
                .body("id", containsInAnyOrder(UNLIMITED_PASS,
                        "50000000-0000-0000-0000-000000000003", "50000000-0000-0000-0000-000000000004",
                        "50000000-0000-0000-0000-000000000005", "50000000-0000-0000-0000-000000000006"));
    }

    @Test
    void eligibility_of_an_unknown_article_should_fail_with_404() {
        as(FRANCOIS).when().get("/{id}/subscriptions", UUID.randomUUID())
                .then().statusCode(404)
                .contentType("application/problem+json")
                .body("code", equalTo("EntityNotFound"));
    }

    @Test
    void article_should_be_returned_with_all_its_attributes() {
        as(FRANCOIS).when().get("/{id}", UNLIMITED_PASS)
                .then().statusCode(200)
                .body("name.content", equalTo("Unlimited pass"),
                        "price.value", equalTo(1200.0f),
                        "profile.name", hasItems("SUBSCRIPTION", "ONE_YEAR"),
                        "grants.name", containsInAnyOrder("SESSION", "COURSE", "PERSONAL_TRAINING"));
    }

    @Test
    void unknown_article_should_fail_with_404() {
        as(FRANCOIS).when().get("/{id}", UUID.randomUUID()).then().statusCode(404);
    }

    @Test
    void creating_an_article_with_an_existing_name_should_fail_with_409() {
        var body = """
                {"name":{"content":"Unlimited pass"},"description":{"content":"duplicate"},
                 "validity":{"from":"2026-01-01"},"price":{"value":10.0},"profile":[{"name":"PASS"}],"grants":[]}""";
        as(FRANCOIS).contentType("application/json").body(body)
                .when().post()
                .then().statusCode(409)
                .body("code", equalTo("AlreadyExisting"));
    }

    @Test
    void created_article_should_be_listed_by_name() {
        var name = "Aqua gym " + System.nanoTime();
        var body = """
                {"name":{"content":"%s"},"description":{"content":"In the pool"},
                 "validity":{"from":"2026-01-01"},"price":{"value":18.0},"profile":[{"name":"SESSION"},{"name":"COURSE"}],"grants":[]}"""
                .formatted(name);
        var id = as(FRANCOIS).contentType("application/json").body(body)
                .when().post()
                .then().statusCode(201)
                .extract().path("id");

        as(FRANCOIS).queryParam("name", "eq:" + name.substring(0, 1).toUpperCase() + name.substring(1).toLowerCase())
                .when().get()
                .then().statusCode(200)
                .body("id.id", containsInAnyOrder(id));
    }

    @Test
    void an_article_is_translated_and_keeps_its_translations_when_a_change_says_nothing_of_them() {
        var article = """
                {"name":{"content":"Yoga doux %d"},"description":{"content":"Pour tous"},"validity":{"from":"2026-01-01"},
                 "price":{"value":18.0},"profile":[{"name":"SESSION"}],"grants":[]%s}""";
        var n = System.nanoTime();
        var id = as(FRANCOIS).contentType("application/json").body(article.formatted(n,
                        ",\"translations\":{\"en\":{\"name\":\" Gentle Yoga \",\"description\":\"For all\",\"objectives\":[\"Breathe\",\" \",\"Stretch\"],\"level\":\"All levels\",\"prerequisites\":\"None\",\"whatToBring\":\"A mat\"},\"de\":{\"name\":\" \"}}"))
                .when().post().then().statusCode(201).extract().<String>path("id");
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200)
                .body("translations.keySet()", contains("en"),
                        "translations.en.name", equalTo("Gentle Yoga"), "translations.en.description", equalTo("For all"),
                        "translations.en.objectives", contains("Breathe", "Stretch"), "translations.en.whatToBring", equalTo("A mat"),
                        "translations.en.level", equalTo("All levels"), "translations.en.prerequisites", equalTo("None"));

        as(FRANCOIS).contentType("application/json").body(article.formatted(n, "")).when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().body("translations.en.name", equalTo("Gentle Yoga"));

        as(FRANCOIS).contentType("application/json").body(article.formatted(n, ",\"translations\":{\"english\":{\"name\":\"Yoga\"}}"))
                .when().put("/{id}", id).then().statusCode(400).body("code", equalTo("LanguageInvalid"));

        as(FRANCOIS).contentType("application/json").body(article.formatted(n, ",\"translations\":{}"))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().body("translations.size()", equalTo(0));
    }

    @Test
    void catalogue_lists_subscriptions_and_passes_on_sale() {
        as(FRANCOIS).queryParam("tag", "SUBSCRIPTION").queryParam("tag", "PASS").queryParam("onSale", true)
                .when().get()
                .then().statusCode(200)
                .body("id.id", containsInAnyOrder(UNLIMITED_PASS, PT_10X,
                        "50000000-0000-0000-0000-000000000003", "50000000-0000-0000-0000-000000000004",
                        "50000000-0000-0000-0000-000000000005", "50000000-0000-0000-0000-000000000007"));
    }

    @Test
    void articles_no_longer_on_sale_are_listed_unless_excluded() {
        as(FRANCOIS).queryParam("tag", "SUBSCRIPTION")
                .when().get()
                .then().statusCode(200)
                .body("id.id", hasItems("50000000-0000-0000-0000-000000000006"));
    }

    @Test
    void filters_combine() {
        as(FRANCOIS).queryParam("tag", "PASS").queryParam("name", "like:%group%")
                .when().get()
                .then().statusCode(200)
                .body("id.id", containsInAnyOrder("50000000-0000-0000-0000-000000000004"));
    }

    @Test
    void a_course_tells_its_objectives_and_conditions() {
        as(FRANCOIS).when().get("/{id}", "10000000-0000-0000-0000-000000000003")
                .then().statusCode(200)
                .body("name.content", equalTo("Bootcamp"),
                        "course.level", equalTo("All levels"),
                        "course.cancellationHours", equalTo(12),
                        "course.objectives", contains("Outdoor circuits combining cardio and strength", "Team spirit and motivation in a group"),
                        "course.whatToBring", equalTo("Clothes for the weather, running shoes, water and a mat."));
    }

    @Test
    void personal_training_is_booked_as_an_appointment_with_a_price_per_format() {
        as(FRANCOIS).when().get("/{id}", PERSONAL_TRAINING)
                .then().statusCode(200)
                .body("appointment.durationMinutes", equalTo(60),
                        "appointment.maxPeople", equalTo(1),
                        "appointment.formats.format", contains("HOME", "REMOTE", "GYM"),
                        "appointment.formats.price", contains(110.0f, 70.0f, 90.0f));
        as(FRANCOIS).when().get("/{id}", "10000000-0000-0000-0000-000000000005")
                .then().statusCode(200)
                .body("appointment.maxPeople", equalTo(4), "appointment.equipmentIncluded", equalTo(true));
    }

    @Test
    void an_appointment_service_is_created_and_checked() {
        var name = "Boxing at home " + System.nanoTime();
        var id = as(FRANCOIS).contentType("application/json").body("""
                        {"name":{"content":"%s"},"description":{"content":"Boxing one to one"},
                         "validity":{"from":"2026-01-01"},"price":{"value":80.0},"profile":[{"name":"SESSION"}],"grants":[],
                         "appointment":{"durationMinutes":45,"formats":[{"format":"HOME","price":80.0}],"maxPeople":2}}""".formatted(name))
                .when().post()
                .then().statusCode(201).extract().path("id");
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200)
                .body("appointment.durationMinutes", equalTo(45), "appointment.formats[0].format", equalTo("HOME"));

        as(FRANCOIS).contentType("application/json").body("""
                        {"name":{"content":"No format %s"},"description":{"content":"-"},
                         "validity":{"from":"2026-01-01"},"price":{"value":80.0},"profile":[],"grants":[],
                         "appointment":{"durationMinutes":45,"formats":[],"maxPeople":5}}""".formatted(name))
                .when().post()
                .then().statusCode(400); // refused while reading the input: the rules are in AppointmentDetailsTest
    }

    @Test
    void a_programme_sells_one_of_the_business_s_templates() {
        as(ch.obya.pta.shopping.Tenancy.LUISA).when().get("/61000000-0000-0000-0000-000000000001").then().statusCode(200)
                .body("profile.name", contains("PROGRAM"), "program", equalTo("72000000-0000-0000-0000-000000000011"));

        var name = "Strong back " + System.nanoTime();
        var template = UUID.randomUUID().toString();
        var id = as(FRANCOIS).contentType("application/json").body("""
                        {"name":{"content":"%s"},"description":{"content":"Six weeks"},
                         "validity":{"from":"2026-01-01"},"price":{"value":49.0},"profile":[{"name":"PROGRAM"}],"grants":[],
                         "program":"%s"}""".formatted(name, template))
                .when().post()
                .then().statusCode(201).extract().path("id");
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("program", equalTo(template));

        // a programme names its template; nothing else names one
        as(FRANCOIS).contentType("application/json").body("""
                        {"name":{"content":"No template %s"},"description":{"content":"-"},
                         "validity":{"from":"2026-01-01"},"price":{"value":49.0},"profile":[{"name":"PROGRAM"}],"grants":[]}""".formatted(name))
                .when().post().then().statusCode(400).body("code", equalTo("ProgramInvalid"));
        as(FRANCOIS).contentType("application/json").body("""
                        {"name":{"content":"A pass %s"},"description":{"content":"-"},
                         "validity":{"from":"2026-01-01"},"price":{"value":49.0},"profile":[{"name":"PASS"}],"grants":[],
                         "program":"%s"}""".formatted(name, template))
                .when().post().then().statusCode(400).body("code", equalTo("ProgramInvalid"));
    }

    private static final String ARTICLE = """
            {"name":{"content":"%s"},"description":{"content":"-"},"validity":{"from":"2026-01-01"},
             "price":{"value":24.0},"profile":[{"name":"%s"}],"grants":[]%s}""";

    private static String created(String tag, String more) {
        return as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted("Article " + System.nanoTime(), tag, more))
                .when().post().then().statusCode(201).extract().path("id");
    }

    @Test
    void a_digital_product_gives_access_to_files_and_links() {
        var id = created("DIGITAL", "");
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("contents", nullValue());

        var pdf = "%PDF-1.7 the training plan".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        // its type is told by its first bytes, whatever is claimed
        String file = as(FRANCOIS).contentType("application/octet-stream").queryParam("name", "Training plan.pdf").body(pdf)
                .when().post("/{id}/contents/files", id).then().statusCode(201)
                .body("title", equalTo("Training plan"), "contentType", equalTo("application/pdf"), "size", equalTo(pdf.length))
                .extract().path("id");
        String link = as(FRANCOIS).contentType("application/json").body("{\"title\":\"The warm-up\",\"url\":\"https://vimeo.com/76979871\"}")
                .when().post("/{id}/contents/links", id).then().statusCode(201).extract().path("id");
        // as the portals ask, for JSON or for anything
        for (var accept : List.of("application/json, application/problem+json;q=0.9", "*/*")) {
            var bytes = as(FRANCOIS).header("Accept", accept).when().get("/{id}/contents/{c}", id, file).then().statusCode(200)
                    .contentType("application/pdf").extract().asByteArray();
            org.assertj.core.api.Assertions.assertThat(bytes).isEqualTo(pdf);
        }
        as(FRANCOIS).when().get("/{id}/contents/{c}", id, link).then().statusCode(404);
        as(LUISA).when().get("/{id}/contents/{c}", id, file).then().statusCode(404);

        // a change of the article keeps them, in their order
        as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted("Plan " + System.nanoTime(), "DIGITAL", ""))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("contents.id", equalTo(List.of(file, link)));

        as(FRANCOIS).when().delete("/{id}/contents/{c}", id, file).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("contents.id", equalTo(List.of(link)));
        as(FRANCOIS).when().get("/{id}/contents/{c}", id, file).then().statusCode(404);
    }

    @Test
    void a_large_file_is_kept_and_a_larger_one_refused() {
        var id = created("DIGITAL", "");
        var sound = new byte[25 * 1024 * 1024];
        sound[0] = 'I';
        sound[1] = 'D';
        sound[2] = '3';
        as(FRANCOIS).contentType("audio/mpeg").queryParam("name", "breath.mp3").body(sound)
                .when().post("/{id}/contents/files", id).then().statusCode(201).body("contentType", equalTo("audio/mpeg"));
        as(FRANCOIS).contentType("audio/mpeg").queryParam("name", "breath.mp3").body(java.util.Arrays.copyOf(sound, sound.length + 1))
                .when().post("/{id}/contents/files", id).then().statusCode(400).body("code", equalTo("ContentInvalid"));
    }

    @Test
    void what_is_not_a_digital_products_content_is_refused() {
        var id = created("DIGITAL", "");
        as(FRANCOIS).contentType("application/pdf").queryParam("name", "plan.pdf").body("<html>not a plan</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .when().post("/{id}/contents/files", id).then().statusCode(400).body("code", equalTo("ContentInvalid"));
        for (var url : List.of("http://example.test/video", "javascript:alert(1)", "https://user@example.test/", "")) {
            as(FRANCOIS).contentType("application/json").body("{\"title\":\"A video\",\"url\":\"%s\"}".formatted(url))
                    .when().post("/{id}/contents/links", id).then().statusCode(400).body("code", equalTo("ContentInvalid"));
        }
        var bottle = created("DRINK", "");
        as(FRANCOIS).contentType("application/json").body("{\"title\":\"A video\",\"url\":\"https://vimeo.com/76979871\"}")
                .when().post("/{id}/contents/links", bottle).then().statusCode(400).body("code", equalTo("ContentInvalid"));
    }

    @Test
    void a_pack_of_exercises_names_the_pack_it_sells() {
        var pack = java.util.UUID.randomUUID();
        var id = created("EXERCISES", ",\"pack\":\"%s\"".formatted(pack));
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("pack", equalTo(pack.toString()));
        as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted("Pack " + System.nanoTime(), "EXERCISES", ""))
                .when().post().then().statusCode(400).body("code", equalTo("PackInvalid"));
        as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted("Pack " + System.nanoTime(), "DRINK", ",\"pack\":\"%s\"".formatted(pack)))
                .when().post().then().statusCode(400).body("code", equalTo("PackInvalid"));
    }

    @Test
    void a_product_is_offered_to_customers_to_other_businesses_or_both() {
        var offers = "/offers";
        var bottle = created("PRODUCT", "");
        as(FRANCOIS).when().get("/{id}", bottle).then().statusCode(200).body("market.clients", equalTo(true), "market.businessPrice", nullValue());
        as(LUISA).when().get(offers).then().statusCode(200).body("id", not(hasItem(bottle)));

        var name = "Crate of bottles " + System.nanoTime();
        as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted(name, "PRODUCT", ",\"market\":{\"clients\":false,\"businessPrice\":180.0}"))
                .when().put("/{id}", bottle).then().statusCode(204);
        // left out of a change: kept
        as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted(name, "PRODUCT", "")).when().put("/{id}", bottle).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", bottle).then().statusCode(200).body("market.clients", equalTo(false), "market.businessPrice", equalTo(180.0f));
        as(LUISA).when().get(offers).then().statusCode(200).body("find { it.id == '%s' }.price".formatted(bottle), equalTo(180.0f),
                "find { it.id == '%s' }.seller".formatted(bottle), equalTo(FRANCOIS));
        as(FRANCOIS).when().get(offers).then().statusCode(200).body("id", not(hasItem(bottle)));

        // a digital product: once there is something to open, whose address is not told
        var video = created("DIGITAL", ",\"market\":{\"clients\":true,\"businessPrice\":40.0}");
        as(LUISA).when().get(offers).then().statusCode(200).body("id", not(hasItem(video)));
        as(FRANCOIS).contentType("application/json").body("{\"title\":\"The warm-up\",\"url\":\"https://vimeo.com/123\"}")
                .when().post("/{id}/contents/links", video).then().statusCode(201);
        as(LUISA).when().get(offers).then().statusCode(200).body("find { it.id == '%s' }.holds".formatted(video), contains("The warm-up"))
                .body(not(org.hamcrest.Matchers.containsString("vimeo.com/123")));

        // no longer on sale
        as(FRANCOIS).when().delete("/{id}", video).then().statusCode(204);
        as(FRANCOIS).contentType("application/json").body(ARTICLE.formatted(name, "PRODUCT", ",\"market\":{\"clients\":true,\"businessPrice\":0}"))
                .when().put("/{id}", bottle).then().statusCode(400);
        // anything else is the customers' only
        var drink = created("DRINK", ",\"market\":{\"clients\":false,\"businessPrice\":40.0}");
        as(FRANCOIS).when().get("/{id}", drink).then().statusCode(200).body("market.clients", equalTo(true), "market.businessPrice", nullValue());
    }

    @Test
    void a_product_is_sold_out_until_said_otherwise() {
        var name = "Bottle " + System.nanoTime();
        var article = """
                {"name":{"content":"%s"},"description":{"content":"750 ml"},"validity":{"from":"2026-01-01"},
                 "price":{"value":24.0},"profile":[{"name":"%s"}],"grants":[]%s}""";
        var id = as(FRANCOIS).contentType("application/json").body(article.formatted(name, "PRODUCT", ""))
                .when().post().then().statusCode(201).extract().path("id");
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("soldOut", equalTo(false));

        as(FRANCOIS).contentType("application/json").body(article.formatted(name, "PRODUCT", ",\"soldOut\":true"))
                .when().put("/{id}", id).then().statusCode(204);
        // left out of a change: kept; still among the articles on sale, to be shown as sold out
        as(FRANCOIS).contentType("application/json").body(article.formatted(name, "PRODUCT", ""))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).queryParam("tag", "PRODUCT").queryParam("onSale", true).when().get().then().statusCode(200)
                .body("find { it.name.content == '%s' }.soldOut".formatted(name), equalTo(true));

        as(FRANCOIS).contentType("application/json").body(article.formatted(name, "PRODUCT", ",\"soldOut\":false"))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("soldOut", equalTo(false));

        // only a product is
        as(FRANCOIS).contentType("application/json").body(article.formatted(name, "DRINK", ",\"soldOut\":true"))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200).body("soldOut", equalTo(false));
    }

    @Test
    void changing_an_article_replaces_its_days_on_sale_and_its_quota() {
        var name = "Card " + System.nanoTime();
        var article = """
                {"name":{"content":"%s"},"description":{"content":"Ten classes"},"validity":%s,
                 "price":{"value":180.0},"profile":[{"name":"PASS"}],"grants":[{"name":"SESSION"}],"quota":%s}""";
        var id = as(FRANCOIS).contentType("application/json")
                .body(article.formatted(name, "{\"from\":\"2026-01-01\"}", "{\"min\":0,\"max\":10}"))
                .when().post().then().statusCode(201).extract().path("id");

        as(FRANCOIS).contentType("application/json")
                .body(article.formatted(name, "{\"from\":\"2027-02-01\",\"to\":\"2027-06-30\"}", "{\"min\":0,\"max\":5}"))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200)
                .body("validity.from", equalTo("2027-02-01"), "validity.to", equalTo("2027-06-30"), "quota.max", equalTo(5));

        // without a last day nor a quota: on sale for good, unlimited
        as(FRANCOIS).contentType("application/json")
                .body(article.formatted(name, "{\"from\":\"2026-03-01\"}", "null"))
                .when().put("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200)
                .body("validity.from", equalTo("2026-03-01"), "validity.to", nullValue(), "quota", nullValue());

        // a patch changes the days it names, the other stays
        as(FRANCOIS).queryParam("validFrom", "2028-01-01").queryParam("validTo", "2028-12-31")
                .when().patch("/{id}", id).then().statusCode(204);
        as(FRANCOIS).queryParam("validFrom", "2028-02-01")
                .when().patch("/{id}", id).then().statusCode(204);
        as(FRANCOIS).when().get("/{id}", id).then().statusCode(200)
                .body("validity.from", equalTo("2028-02-01"), "validity.to", equalTo("2028-12-31"));
    }
}
