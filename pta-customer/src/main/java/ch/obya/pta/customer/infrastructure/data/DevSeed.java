package ch.obya.pta.customer.infrastructure.data;

import java.time.LocalDate;
import java.util.List;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import com.mongodb.client.model.Filters;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;

import ch.obya.pta.customer.domain.vo.Person;

/**
 * Development and test data only, written again at each start. Alice holds an "Unlimited pass" (article of
 * pta-shopping's seed), Bob has no subscription. Their ids are the customer_id attribute of the matching users in
 * pta-www's Keycloak realm.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    void onStart(@Observes StartupEvent event) {
        var customers = customers(LocalDate.now());
        MongoCustomerEntity.delete(Filters.in("_id", customers.stream().map(c -> c.id).toList()))
                .flatMap(n -> MongoCustomerEntity.persist(customers))
                .await().indefinitely();
    }

    static List<MongoCustomerEntity> customers(LocalDate today) {
        var alice = customer("20000000-0000-0000-0000-00000000000a", "Ms", "Alice", "Martin", LocalDate.of(1990, 4, 12),
                Person.Gender.FEMALE, "Rue du Lac 12", "1003", "Lausanne", "VD", "alice@example.ch", "+41791234567");
        var pass = new MongoCustomerEntity.SubscriptionDocument();
        pass.id = "40000000-0000-0000-0000-000000000001";
        pass.articleId = "50000000-0000-0000-0000-000000000001";
        pass.validFrom = today.minusDays(30);
        pass.validTo = today.plusDays(335);
        alice.subscriptions.add(pass);
        var bob = customer("20000000-0000-0000-0000-00000000000b", "Mr", "Bob", "Keller", LocalDate.of(1985, 9, 30),
                Person.Gender.MALE, "Bahnhofstrasse 1", "8001", "Zurich", "ZH", "bob@example.ch", "+41797654321");
        return List.of(alice, bob);
    }

    private static MongoCustomerEntity customer(String id, String salutation, String firstName, String lastName, LocalDate birth,
                                                Person.Gender gender, String streetNo, String zip, String city, String region,
                                                String email, String phone) {
        var c = new MongoCustomerEntity();
        c.id = id;
        c.salutation = salutation;
        c.firstName = firstName;
        c.lastName = lastName;
        c.birth = birth;
        c.gender = gender;
        c.streetNo = streetNo;
        c.zip = zip;
        c.city = city;
        c.region = region;
        c.country = "CH";
        c.email = email;
        c.phone = phone;
        c.notes = "Seeded for development";
        return c;
    }
}
