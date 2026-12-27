package ch.obya.pta.shopping.domain.vo;

import java.util.Set;
import java.util.stream.Collectors;

public record Tag(String name) {

    public enum Default {
        SESSION, COURSE, PERSONAL_TRAINING,
        SUBSCRIPTION, PASS,
        /** a pass to try: for someone who has never been a customer of the business */
        TRIAL,
        ONE_YEAR, THREE_MONTHS, TWO_MONTHS, ONE_MONTH, ONE_WEEK, ONE_DAY, ONE_SESSION,
        DRINK, SNACK, MASS_GAINER,
        WELLNESS, SAUNA, HAMMAM, SWIMMING, MASSAGE,
        FREE, CHARGEABLE,
        /** a programme of exercises (one of the business's templates, pta-training's), the customer's own once bought */
        PROGRAM,
        /** a physical product (a drink, equipment…): paid online, collected at the studio */
        PRODUCT,
        /** a digital product (files, links to videos): paid online, opened in the customer's account */
        DIGITAL,
        /** a pack of exercises (one of the business's, pta-training's): paid online, opened in the customer's account */
        EXERCISES;

        public Tag toTag() {
            return from(this);
        }
    }

    public static Tag from(Default tag) {
        return new Tag(tag.name());
    }

    public static Set<Tag> fromMany(String tags) {
        return Set.of(tags.split(",")).stream()
                .map(Tag::new)
                .collect(Collectors.toSet());
    }
}


