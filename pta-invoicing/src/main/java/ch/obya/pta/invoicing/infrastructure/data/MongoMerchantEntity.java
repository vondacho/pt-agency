package ch.obya.pta.invoicing.infrastructure.data;

import java.time.Instant;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.invoicing.domain.Merchant;

/** A business's merchant account: one document per business, whose id is the business's slug. */
@MongoEntity(collection = "merchant")
public class MongoMerchantEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public String account;
    public boolean chargesEnabled;
    public boolean detailsSubmitted;
    public boolean payoutsEnabled;
    public Instant updatedAt;

    static MongoMerchantEntity of(String tenant, Merchant merchant) {
        var e = new MongoMerchantEntity();
        e.id = tenant;
        e.tenantId = tenant;
        e.account = merchant.account();
        e.chargesEnabled = merchant.chargesEnabled();
        e.detailsSubmitted = merchant.detailsSubmitted();
        e.payoutsEnabled = merchant.payoutsEnabled();
        e.updatedAt = merchant.updatedAt();
        return e;
    }

    Merchant toDomain() {
        return new Merchant(account, chargesEnabled, detailsSubmitted, payoutsEnabled, updatedAt);
    }
}
