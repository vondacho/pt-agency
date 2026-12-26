package ch.obya.pta.booking.infrastructure.web;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

/** A business's instructors and venues are registered, changed and removed by id, each business its own. */
@QuarkusTest
class RegistryResourceTest {

    static final String COACH = "62000000-0000-0000-0000-0000000000c1";
    static final String OTHER_COACH = "62000000-0000-0000-0000-0000000000c2";
    static final String HALL = "72000000-0000-0000-0000-0000000000a1";

    @Test
    void an_instructor_is_registered_changed_and_removed() {
        as(LUISA).contentType("application/json").body("""
                {"name":"Nina Berg","bio":"Ski instructor","account":"acct-nina"}""")
                .when().put("/instructors/{id}", COACH).then().statusCode(201).body("name", equalTo("Nina Berg"));
        as(LUISA).contentType("application/json").body("""
                {"name":"Nina Berg-Meier","bio":"Ski and snowboard","account":"acct-nina"}""")
                .when().put("/instructors/{id}", COACH).then().statusCode(200).body("name", equalTo("Nina Berg-Meier"));
        as(LUISA).queryParam("account", "acct-nina").when().get("/instructors")
                .then().statusCode(200).body("id", hasItem(COACH));
        // the business's own: another business knows nothing of her
        as(FRANCOIS).when().get("/instructors/{id}", COACH).then().statusCode(404);

        // one instructor per account in a business
        as(LUISA).contentType("application/json").body("""
                {"name":"Someone else","account":"acct-nina"}""")
                .when().put("/instructors/{id}", OTHER_COACH).then().statusCode(409).body("code", equalTo("AccountTaken"));
        as(LUISA).contentType("application/json").body("""
                {"bio":"no name"}""")
                .when().put("/instructors/{id}", OTHER_COACH).then().statusCode(400);

        as(FRANCOIS).when().delete("/instructors/{id}", COACH).then().statusCode(404);
        as(LUISA).when().delete("/instructors/{id}", COACH).then().statusCode(204);
        as(LUISA).when().get("/instructors").then().statusCode(200).body("id", not(hasItem(COACH)));
        as(LUISA).when().delete("/instructors/{id}", COACH).then().statusCode(404);
    }

    @Test
    void a_venue_is_registered_changed_and_removed() {
        as(LUISA).contentType("application/json").body("""
                {"name":"Salle Nord","address":"Rue du Lac 1, 1003 Lausanne","accessNotes":"2nd floor"}""")
                .when().put("/venues/{id}", HALL).then().statusCode(201).body("address", equalTo("Rue du Lac 1, 1003 Lausanne"));
        as(LUISA).contentType("application/json").body("""
                {"name":"Salle Nord","address":"Rue du Lac 3, 1003 Lausanne"}""")
                .when().put("/venues/{id}", HALL).then().statusCode(200);
        as(LUISA).when().get("/venues/{id}", HALL).then().statusCode(200).body("address", equalTo("Rue du Lac 3, 1003 Lausanne"));
        as(FRANCOIS).when().get("/venues/{id}", HALL).then().statusCode(404);
        as(LUISA).when().delete("/venues/{id}", HALL).then().statusCode(204);
        as(LUISA).when().get("/venues/{id}", HALL).then().statusCode(404);
    }

    @Test
    void a_venue_tells_its_country() {
        var id = "72000000-0000-0000-0000-0000000000a3";
        as(LUISA).contentType("application/json").body("{\"name\":\"Salle Nord\",\"country\":\"PT\"}")
                .when().put("/venues/{id}", id).then().statusCode(201).body("country", equalTo("PT"));
        for (var country : new String[]{"pt", "PRT", ""}) {
            as(LUISA).contentType("application/json").body("{\"name\":\"Salle Nord\",\"country\":\"" + country + "\"}")
                    .when().put("/venues/{id}", id).then().statusCode(400).body("code", equalTo("CountryInvalid"));
        }
        as(LUISA).when().get("/venues/{id}", id).then().statusCode(200).body("country", equalTo("PT"));
        as(LUISA).contentType("application/json").body("{\"name\":\"Salle Nord\"}")
                .when().put("/venues/{id}", id).then().statusCode(200).body("country", nullValue());
        as(LUISA).when().delete("/venues/{id}", id).then().statusCode(204);
    }

    @Test
    void a_venue_is_placed_on_the_map_and_taken_off_it() {
        var placed = "72000000-0000-0000-0000-0000000000a2";
        as(LUISA).contentType("application/json").body("""
                {"name":"Salle Sud","position":{"latitude":46.5147,"longitude":-6.6219}}""")
                .when().put("/venues/{id}", placed).then().statusCode(201);
        as(LUISA).when().get("/venues/{id}", placed).then().statusCode(200)
                .body("position.latitude", equalTo(46.5147f), "position.longitude", equalTo(-6.6219f));

        // off the map, or half a position: refused, the venue unchanged
        for (var position : new String[]{"{\"latitude\":90.1,\"longitude\":6}", "{\"latitude\":46,\"longitude\":-181}"}) {
            as(LUISA).contentType("application/json").body("{\"name\":\"Salle Sud\",\"position\":" + position + "}")
                    .when().put("/venues/{id}", placed).then().statusCode(400).body("code", equalTo("PositionInvalid"));
        }
        as(LUISA).contentType("application/json").body("""
                {"name":"Salle Sud","position":{"latitude":46.5}}""")
                .when().put("/venues/{id}", placed).then().statusCode(400).body("code", equalTo("AttributeNotNull"));
        as(LUISA).when().get("/venues/{id}", placed).then().body("position.latitude", equalTo(46.5147f));

        as(LUISA).contentType("application/json").body("""
                {"name":"Salle Sud"}""").when().put("/venues/{id}", placed).then().statusCode(200);
        as(LUISA).when().get("/venues/{id}", placed).then().statusCode(200).body("position", nullValue());
        as(LUISA).when().delete("/venues/{id}", placed).then().statusCode(204);
    }
}
