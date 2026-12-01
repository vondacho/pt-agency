package ch.obya.pta.shopping.infrastructure.data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import com.mongodb.client.model.Filters;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;

/**
 * Development and test data only, written again at each start (dates are relative to today). Session article ids
 * match the articleId of pta-booking's seeded sessions; subscription article ids match the articleId of
 * pta-customer's seeded subscriptions.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    void onStart(@Observes StartupEvent event) {
        var articles = articles(LocalDate.now());
        MongoArticleEntity.delete(Filters.in("_id", articles.stream().map(a -> a.id).toList()))
                .flatMap(deleted -> MongoArticleEntity.persist(articles))
                .await().indefinitely();
    }

    static List<MongoArticleEntity> articles(LocalDate today) {
        var from = today.minusDays(365);
        var all = new ArrayList<MongoArticleEntity>();
        all.add(course(article("10000000-0000-0000-0000-000000000001", "Personal training", "One-to-one coaching session",
                        from, null, 90.0, null, null, Set.of("SESSION", "PERSONAL_TRAINING"), Set.of()),
                "All levels", 24,
                "From 16 years. Tell your coach about any injury or health condition.",
                "Sports clothes and indoor shoes, a towel, water.",
                "A programme built on your goals and your level",
                "Technique and posture corrected one to one",
                "Progress measured from session to session"));
        // personal training is booked in the coach's free slots: at home, remotely or in the gym
        appointment(all.get(0), 60, 1, false, "HOME", 110.0, "REMOTE", 70.0, "GYM", 90.0);
        all.add(appointment(course(article("10000000-0000-0000-0000-000000000005", "Training together",
                        "Personal training shared with up to three friends", from, null, 140.0, null, null,
                        Set.of("SESSION", "PERSONAL_TRAINING"), Set.of()),
                "All levels", 24,
                "From 16 years. Each participant tells the coach about any injury.",
                "Sports clothes, water. The coach brings the equipment.",
                "Train with friends at a shared price",
                "A programme fitted to the group"),
                60, 4, true, "HOME", 140.0, "GYM", 120.0));
        all.add(course(article("10000000-0000-0000-0000-000000000002", "Small group hiit", "High-intensity interval training in a small group",
                        from, null, 25.0, null, null, Set.of("SESSION", "COURSE"), Set.of()),
                "Intermediate", 12,
                "From 16 years. Regular physical activity recommended: high-intensity intervals.",
                "Indoor shoes, a towel, water.",
                "Raise your cardio capacity with short intense intervals",
                "Full-body strength with body weight and kettlebells",
                "Burn energy efficiently in under an hour"));
        all.add(course(article("10000000-0000-0000-0000-000000000003", "Bootcamp", "Outdoor circuit training",
                        from, null, 20.0, null, null, Set.of("SESSION", "COURSE"), Set.of()),
                "All levels", 12,
                "From 14 years. Held outdoors in any weather, except storms.",
                "Clothes for the weather, running shoes, water and a mat.",
                "Outdoor circuits combining cardio and strength",
                "Team spirit and motivation in a group"));
        all.add(course(article("10000000-0000-0000-0000-000000000004", "Mobility & stretching", "Mobility, flexibility and recovery",
                        from, null, 20.0, null, null, Set.of("SESSION", "COURSE"), Set.of()),
                "All levels", 6,
                "No prerequisite: suitable for beginners and recovery.",
                "Comfortable clothes. Mats are provided.",
                "Gain range of motion in hips, shoulders and spine",
                "Recover better between intense sessions",
                "Breathing and relaxation techniques"));
        // the unlimited pass gives access to every session
        all.add(article("50000000-0000-0000-0000-000000000001", "Unlimited pass",
                "Unlimited access to group courses and personal training for one year", from, null, 1200.0, null, null,
                Set.of("SUBSCRIPTION", "ONE_YEAR"), Set.of("SESSION", "COURSE", "PERSONAL_TRAINING")));
        // the 10x pass gives access to personal training only
        all.add(article("50000000-0000-0000-0000-000000000002", "Personal training 10x",
                "Ten personal training sessions, to use within a year", from, null, 800.0, 0, 10,
                Set.of("PASS", "ONE_YEAR"), Set.of("SESSION", "PERSONAL_TRAINING")));
        // group passes give access to group courses
        all.add(article("50000000-0000-0000-0000-000000000003", "Monthly group pass",
                "Unlimited group courses for one month", from, null, 139.0, null, null,
                Set.of("SUBSCRIPTION", "ONE_MONTH"), Set.of("SESSION", "COURSE")));
        all.add(article("50000000-0000-0000-0000-000000000004", "10-session group card",
                "Ten group courses, to use within a year", from, null, 220.0, 0, 10,
                Set.of("PASS", "ONE_YEAR"), Set.of("SESSION", "COURSE")));
        all.add(article("50000000-0000-0000-0000-000000000005", "Trial week",
                "Discover our group courses for one week", from, null, 29.0, null, null,
                Set.of("SUBSCRIPTION", "ONE_WEEK"), Set.of("SESSION", "COURSE")));
        // no longer on sale: must not appear in the shop
        all.add(article("50000000-0000-0000-0000-000000000006", "Summer pass",
                "Group courses all summer long", from, today.minusDays(30), 249.0, null, null,
                Set.of("SUBSCRIPTION", "THREE_MONTHS"), Set.of("SESSION", "COURSE")));
        return all;
    }

    private static MongoArticleEntity article(String id, String name, String description, LocalDate from, LocalDate to,
                                              double price, Integer quotaMin, Integer quotaMax,
                                              Set<String> profile, Set<String> grants) {
        var a = new MongoArticleEntity();
        a.id = id;
        a.name = name;
        a.description = description;
        a.validFrom = from;
        a.validTo = to;
        a.price = price;
        a.quotaMin = quotaMin;
        a.quotaMax = quotaMax;
        a.profile = new java.util.HashSet<>(profile);
        a.grants = new java.util.HashSet<>(grants);
        return a;
    }

    /** Booked as an appointment: duration, people, equipment, then format and price pairs. */
    private static MongoArticleEntity appointment(MongoArticleEntity a, int minutes, int maxPeople, boolean equipment,
                                                  Object... formatsAndPrices) {
        a.appointmentMinutes = minutes;
        a.maxPeople = maxPeople;
        a.equipmentIncluded = equipment;
        a.appointmentFormats = new ArrayList<>();
        for (int i = 0; i < formatsAndPrices.length; i += 2) {
            var f = new MongoArticleEntity.FormatDocument();
            f.format = ch.obya.pta.shopping.domain.vo.AppointmentDetails.Format.valueOf((String) formatsAndPrices[i]);
            f.price = (Double) formatsAndPrices[i + 1];
            a.appointmentFormats.add(f);
        }
        return a;
    }

    private static MongoArticleEntity course(MongoArticleEntity a, String level, int cancellationHours,
                                             String prerequisites, String whatToBring, String... objectives) {
        a.level = level;
        a.cancellationHours = cancellationHours;
        a.prerequisites = prerequisites;
        a.whatToBring = whatToBring;
        a.objectives = new ArrayList<>(List.of(objectives));
        return a;
    }
}
