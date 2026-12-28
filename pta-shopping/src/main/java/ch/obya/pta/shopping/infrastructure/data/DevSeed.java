package ch.obya.pta.shopping.infrastructure.data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.infrastructure.data.postgresql.ArticleDocument;

/**
 * Development and test data only, written again at each start (dates are relative to today), for two businesses:
 * François Marques (personal training, {@link #FRANCOIS}) and Luisa Castañeda (Zumba classes, {@link #LUISA}).
 * Session article ids match the articleId of pta-booking's seeded sessions; subscription article ids match the
 * articleId of pta-customer's seeded subscriptions. Written through the repository: the same with either storage.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    public static final String FRANCOIS = "francois-marques";
    public static final String LUISA = "luisa-castaneda";

    @Inject
    ArticleRepository repository;

    @Inject
    Tenants tenants;

    void onStart(@Observes StartupEvent event) {
        var today = LocalDate.now();
        save(FRANCOIS, articles(today)).flatMap(x -> save(LUISA, zumba(today))).await().indefinitely();
    }

    private Uni<Void> save(String business, List<Seeded> articles) {
        return tenants.run(TenantId.of(business), () -> Multi.createFrom().iterable(articles)
                .onItem().transformToUniAndConcatenate(a -> {
                    var article = a.document().toDomain(a.id());
                    return repository.save(article.id(), article.state());
                })
                .collect().last().replaceWithVoid());
    }

    /** An article to seed: its id and its document. */
    record Seeded(String id, ArticleDocument document) {
    }

    static List<Seeded> articles(LocalDate today) {
        var from = today.minusDays(365);
        var all = new ArrayList<Seeded>();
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
        // to try: for who has never been his customer
        all.add(article("50000000-0000-0000-0000-000000000005", "Trial week",
                "Discover our group courses for one week", from, null, 29.0, null, null,
                Set.of("SUBSCRIPTION", "ONE_WEEK", "TRIAL"), Set.of("SESSION", "COURSE")));
        all.add(article("50000000-0000-0000-0000-000000000007", "Personal training trial",
                "One personal training session to try, within a month", from, null, 20.0, 0, 1,
                Set.of("PASS", "ONE_MONTH", "TRIAL"), Set.of("SESSION", "PERSONAL_TRAINING")));
        // a digital product: a link here (files are uploaded)
        var video = article("60000000-0000-0000-0000-000000000004", "Mobility at home, on video",
                "Six short sessions to follow at home, yours for good", from, null, 49.0, null, null, Set.of("DIGITAL"), Set.of());
        video.document().contents = new ArrayList<>(List.of(new ArticleDocument.ContentDocument(new ch.obya.pta.shopping.domain.vo.Content(
                java.util.UUID.fromString("60000000-0000-0000-0001-000000000001"), "Hips and back", "https://vimeo.com/76979871", null, null, null))));
        all.add(video);
        // no longer on sale: must not appear in the shop
        all.add(article("50000000-0000-0000-0000-000000000006", "Summer pass",
                "Group courses all summer long", from, today.minusDays(30), 249.0, null, null,
                Set.of("SUBSCRIPTION", "THREE_MONTHS"), Set.of("SESSION", "COURSE")));
        return all;
    }

    /** Luisa's catalogue: Zumba classes open to all, paid per class or with her cards and passes. */
    static List<Seeded> zumba(LocalDate today) {
        var from = today.minusDays(365);
        var all = new ArrayList<Seeded>();
        all.add(course(article("11000000-0000-0000-0000-000000000001", "Zumba",
                        "Un cours de danse fitness sur des rythmes latins, ouvert à tous", from, null, 20.0, null, null,
                        Set.of("SESSION", "COURSE", "ZUMBA"), Set.of()),
                "Tous niveaux", 12,
                "Aucun prérequis : chacun danse à son rythme.",
                "Une tenue confortable, des baskets propres, une gourde.",
                "Se dépenser en dansant sur des rythmes latins",
                "Gagner en coordination et en endurance",
                "Partager la joie du mouvement en groupe"));
        all.add(course(article("11000000-0000-0000-0000-000000000002", "Zumba Gold",
                        "La Zumba en douceur, pour les seniors et la reprise", from, null, 18.0, null, null,
                        Set.of("SESSION", "COURSE", "ZUMBA"), Set.of()),
                "Débutant", 12,
                "Aucun prérequis. Parlez à Luisa de toute douleur ou contre-indication.",
                "Une tenue confortable, des chaussures stables, une gourde.",
                "Bouger en douceur et garder la forme",
                "Équilibre, mobilité et mémoire des pas"));
        translated(all.get(0), "en", "Zumba", "A dance fitness class to Latin rhythms, open to all",
                "All levels", "No prerequisite: everyone dances at their own pace.",
                "Comfortable clothes, clean trainers, a water bottle.",
                "Burn energy dancing to Latin rhythms",
                "Build coordination and endurance",
                "Share the joy of moving as a group");
        translated(all.get(1), "en", "Gentle Zumba", "Zumba taken gently, for seniors and a fresh start",
                "Beginner", "No prerequisite. Tell Luisa about any pain or health condition.",
                "Comfortable clothes, stable shoes, a water bottle.",
                "Move gently and stay in shape",
                "Balance, mobility and memory for the steps");
        // to try a class: for who has never been her customer
        all.add(article("51000000-0000-0000-0000-000000000003", "Cours d'essai",
                "Un cours de Zumba pour essayer, à utiliser dans le mois", from, null, 10.0, 0, 1,
                Set.of("PASS", "TRIAL", "ONE_MONTH"), Set.of("SESSION", "COURSE", "ZUMBA")));
        all.add(article("51000000-0000-0000-0000-000000000001", "Carte 10 cours",
                "Dix cours de Zumba, à utiliser dans l'année", from, null, 170.0, 0, 10,
                Set.of("PASS", "ONE_YEAR"), Set.of("SESSION", "COURSE", "ZUMBA")));
        all.add(article("51000000-0000-0000-0000-000000000002", "Abonnement mensuel",
                "Tous les cours de Zumba pendant un mois", from, null, 79.0, null, null,
                Set.of("SUBSCRIPTION", "ONE_MONTH"), Set.of("SESSION", "COURSE", "ZUMBA")));
        translated(all.get(2), "en", "Trial class", "One Zumba class to try, within a month", null, null, null);
        translated(all.get(3), "en", "10-class card", "Ten Zumba classes, to use within a year", null, null, null);
        // her template "Dance fit, 4 weeks" (pta-training's DevSeed.DANCE_FIT), the customer's own once bought
        var danceFit = article("61000000-0000-0000-0000-000000000001", "Programme Dance fit",
                "Quatre semaines d'exercices à la maison entre les cours, à votre nom", from, null, 39.0, null, null,
                Set.of("PROGRAM"), Set.of());
        danceFit.document().program = java.util.UUID.fromString("72000000-0000-0000-0000-000000000011");
        all.add(danceFit);
        // physical products (the bottle offered to other businesses too): paid online, collected at the studio
        all.add(article("61000000-0000-0000-0000-000000000002", "Gourde Luisa Move",
                "Gourde en inox, 750 ml", from, null, 24.0, null, null, Set.of("PRODUCT"), Set.of()));
        all.get(all.size() - 1).document().businessPrice = 16.0;
        var shirt = article("61000000-0000-0000-0000-000000000003", "T-shirt Zumba",
                "En coton bio, coupe ample", from, null, 35.0, null, null, Set.of("PRODUCT"), Set.of());
        shirt.document().soldOut = true;
        all.add(shirt);
        // a digital product (a link here: files are uploaded), and a pack of exercises (pta-training's "Latin cardio")
        var warmUp = article("61000000-0000-0000-0000-000000000004", "Échauffement Zumba en vidéo",
                "Dix minutes pour se mettre en route, à la maison", from, null, 12.0, null, null, Set.of("DIGITAL"), Set.of());
        warmUp.document().contents = new ArrayList<>(List.of(new ArticleDocument.ContentDocument(new ch.obya.pta.shopping.domain.vo.Content(
                java.util.UUID.fromString("61000000-0000-0000-0001-000000000001"), "L'échauffement", "https://vimeo.com/76979871", null, null, null))));
        warmUp.document().businessPrice = 40.0;
        all.add(warmUp);
        var latin = article("61000000-0000-0000-0000-000000000005", "Exercices cardio latino",
                "Des pas de danse qui font monter le cardio", from, null, 15.0, null, null, Set.of("EXERCISES"), Set.of());
        latin.document().pack = java.util.UUID.fromString("73000000-0000-0000-0000-000000000011");
        all.add(latin);
        return all;
    }

    private static Seeded article(String id, String name, String description, LocalDate from, LocalDate to,
                                  double price, Integer quotaMin, Integer quotaMax,
                                  Set<String> profile, Set<String> grants) {
        var a = new ArticleDocument();
        a.name = name;
        a.description = description;
        a.validFrom = from;
        a.validTo = to;
        a.price = price;
        a.quotaMin = quotaMin;
        a.quotaMax = quotaMax;
        a.profile = new java.util.HashSet<>(profile);
        a.grants = new java.util.HashSet<>(grants);
        return new Seeded(id, a);
    }

    private static void translated(Seeded seeded, String language, String name, String description,
                                   String level, String prerequisites, String whatToBring, String... objectives) {
        var a = seeded.document();
        if (a.translations == null) a.translations = new java.util.TreeMap<>();
        a.translations.put(language, new ArticleDocument.Translated(
                new ch.obya.pta.shopping.domain.vo.Translation(name, description, List.of(objectives), level, prerequisites, whatToBring)));
    }

    /** Booked as an appointment: duration, people, equipment, then format and price pairs. */
    private static Seeded appointment(Seeded seeded, int minutes, int maxPeople, boolean equipment,
                                      Object... formatsAndPrices) {
        var a = seeded.document();
        a.appointmentMinutes = minutes;
        a.maxPeople = maxPeople;
        a.equipmentIncluded = equipment;
        a.appointmentFormats = new ArrayList<>();
        for (int i = 0; i < formatsAndPrices.length; i += 2) {
            a.appointmentFormats.add(new ArticleDocument.Format(
                    ch.obya.pta.shopping.domain.vo.AppointmentDetails.Format.valueOf((String) formatsAndPrices[i]),
                    (Double) formatsAndPrices[i + 1]));
        }
        return seeded;
    }

    private static Seeded course(Seeded seeded, String level, int cancellationHours,
                                 String prerequisites, String whatToBring, String... objectives) {
        var a = seeded.document();
        a.level = level;
        a.cancellationHours = cancellationHours;
        a.prerequisites = prerequisites;
        a.whatToBring = whatToBring;
        a.objectives = new ArrayList<>(List.of(objectives));
        return seeded;
    }
}
