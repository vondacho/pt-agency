package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;

/** An instructor's current ratings, whose id is the instructor's: article id → score. */
public class RatingDocument {

    public String id;
    public Map<String, Integer> scores = new HashMap<>();

    RatingDocument set(Ratings ratings) {
        id = ratings.instructor().id().toString();
        ratings.scores().forEach((article, score) -> scores.put(article.id().toString(), score));
        return this;
    }

    Ratings toDomain() {
        var byArticle = new HashMap<ArticleId, Integer>();
        scores.forEach((article, score) -> byArticle.put(new ArticleId(UUID.fromString(article)), score));
        return new Ratings(new InstructorId(UUID.fromString(id)), byArticle);
    }
}
