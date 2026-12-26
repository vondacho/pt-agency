package ch.obya.pta.booking.infrastructure.data;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;

/** An instructor's current ratings, whose id is the instructor's: article id → score. */
@MongoEntity(collection = "rating")
public class MongoRatingEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business the ratings belong to. */
    public String tenantId;
    public Map<String, Integer> scores = new HashMap<>();

    MongoRatingEntity set(Ratings ratings) {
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
