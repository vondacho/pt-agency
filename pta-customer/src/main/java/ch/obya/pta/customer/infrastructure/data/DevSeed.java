package ch.obya.pta.customer.infrastructure.data;

import java.time.LocalDate;
import java.util.List;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.vo.Person;
import ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument;

/**
 * Development and test data only, written again at each start, for two businesses. Fabien Gérard's
 * ({@link #FABIEN}): Alice holds an "Unlimited pass" (article of pta-shopping's seed), Bob has no subscription; their
 * ids are the metadata customers.fabien-gerard of their accounts (pta-auth/zitadel/setup/dev.json). Lucia Núñez's
 * ({@link #LUCIA}): Camille and Sofia, each with a 10-class card ({@code 3100…000n}), booked for her next class.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    public static final String FABIEN = "fabien-gerard";
    public static final String LUCIA = "lucia-nunez";

    @Inject
    CustomerRepository repository;

    @Inject
    Tenants tenants;

    /** Written through the repository: the same with either storage. */
    void onStart(@Observes StartupEvent event) {
        save(FABIEN, customers(LocalDate.now())).flatMap(x -> save(LUCIA, zumba(LocalDate.now()))).await().indefinitely();
    }

    private Uni<Void> save(String business, List<CustomerDocument> customers) {
        return tenants.run(TenantId.of(business), () -> Multi.createFrom().iterable(customers)
                .onItem().transformToUniAndConcatenate(c -> repository.save(c.toDomain()))
                .collect().last().replaceWithVoid());
    }

    static List<CustomerDocument> customers(LocalDate today) {
        var alice = customer("20000000-0000-0000-0000-00000000000a", "Ms", "Alice", "Martin", LocalDate.of(1990, 4, 12),
                Person.Gender.FEMALE, "Rue du Lac 12", "1003", "Lausanne", "VD", "alice@example.ch", "+41791234567");
        alice.notes = "Weak lower back: core work before any lifting.";
        var pass = new CustomerDocument.SubscriptionDocument();
        pass.id = "40000000-0000-0000-0000-000000000001";
        pass.articleId = "50000000-0000-0000-0000-000000000001";
        pass.validFrom = today.minusDays(30);
        pass.validTo = today.plusDays(335);
        alice.subscriptions.add(pass);
        var bob = customer("20000000-0000-0000-0000-00000000000b", "Mr", "Bob", "Keller", LocalDate.of(1985, 9, 30),
                Person.Gender.MALE, "Bahnhofstrasse 1", "8001", "Zurich", "ZH", "bob@example.ch", "+41797654321");
        var all = new java.util.ArrayList<>(List.of(alice, bob));
        all.addAll(regulars(today));
        return all;
    }

    /**
     * Fabien's regulars, the participants pta-booking's seeded sessions are booked by ({@code 2000…000n}), each with
     * the unlimited pass {@code 3000…000n} they book with.
     */
    static List<CustomerDocument> regulars(LocalDate today) {
        var regulars = List.of(
                customer("20000000-0000-0000-0000-000000000001", "Ms", "Nora", "Fischer", LocalDate.of(1979, 6, 3),
                        Person.Gender.FEMALE, "Avenue d'Ouchy 21", "1006", "Lausanne", "VD", "nora@example.ch", "+41791000001"),
                customer("20000000-0000-0000-0000-000000000002", "Mr", "Julien", "Favre", LocalDate.of(1992, 1, 17),
                        Person.Gender.MALE, "Rue de Bourg 8", "1003", "Lausanne", "VD", "julien@example.ch", "+41791000002"),
                customer("20000000-0000-0000-0000-000000000003", "Ms", "Ana", "Costa", LocalDate.of(1987, 10, 9),
                        Person.Gender.FEMALE, "Chemin du Muveran 5", "1004", "Lausanne", "VD", "ana@example.ch", "+41791000003"),
                customer("20000000-0000-0000-0000-000000000004", "Mr", "Thomas", "Meier", LocalDate.of(1975, 3, 28),
                        Person.Gender.MALE, "Route de Berne 40", "1010", "Lausanne", "VD", "thomas@example.ch", "+41791000004"),
                customer("20000000-0000-0000-0000-000000000005", "Ms", "Elena", "Rossi", LocalDate.of(1998, 8, 14),
                        Person.Gender.FEMALE, "Rue du Valentin 2", "1004", "Lausanne", "VD", "elena@example.ch", "+41791000005"),
                customer("20000000-0000-0000-0000-000000000006", "Mr", "David", "Blanc", LocalDate.of(1983, 12, 1),
                        Person.Gender.MALE, "Avenue de Morges 60", "1004", "Lausanne", "VD", "david@example.ch", "+41791000006"));
        // what the coaches should know, nothing for the others
        regulars.forEach(c -> c.notes = null);
        regulars.get(0).notes = "Knee surgery in 2025: no deep squats, no jumps.";
        regulars.get(3).notes = "Back pain: core work before any lifting.";
        for (var c : regulars) {
            var pass = new CustomerDocument.SubscriptionDocument();
            pass.id = "30" + c.id.substring(2);
            pass.articleId = "50000000-0000-0000-0000-000000000001";
            pass.validFrom = today.minusDays(60);
            pass.validTo = today.plusDays(305);
            c.subscriptions.add(pass);
        }
        return regulars;
    }

    /** Lucia's participants, each with a 10-class card (pta-shopping's 51000000-…-1). */
    static List<CustomerDocument> zumba(LocalDate today) {
        var camille = customer("21000000-0000-0000-0000-000000000001", "Ms", "Camille", "Roux", LocalDate.of(1994, 2, 8),
                Person.Gender.FEMALE, "Avenue de Cour 30", "1007", "Lausanne", "VD", "camille@example.ch", "+41791112233");
        var sofia = customer("21000000-0000-0000-0000-000000000002", "Ms", "Sofia", "Mendes", LocalDate.of(1988, 11, 21),
                Person.Gender.FEMALE, "Chemin des Roses 4", "1020", "Renens", "VD", "sofia@example.ch", "+41794445566");
        for (var c : List.of(camille, sofia)) {
            var card = new CustomerDocument.SubscriptionDocument();
            card.id = "31" + c.id.substring(2);
            card.articleId = "51000000-0000-0000-0000-000000000001";
            card.validFrom = today.minusDays(10);
            card.validTo = today.plusDays(355);
            card.quotaMin = 0;
            card.quotaMax = 10;
            card.credits = 10;
            c.subscriptions.add(card);
        }
        return List.of(camille, sofia);
    }


    private static CustomerDocument customer(String id, String salutation, String firstName, String lastName, LocalDate birth,
                                                Person.Gender gender, String streetNo, String zip, String city, String region,
                                                String email, String phone) {
        var c = new CustomerDocument();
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
