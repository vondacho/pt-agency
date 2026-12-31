package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.conversions.Bson;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.vo.*;

/**
 * A customer with its subscriptions and subscription requests: one document, so that they are saved atomically.
 * Its id is the customer's (a UUID, as a string).
 */
@MongoEntity(collection = "customer")
public class MongoCustomerEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business the customer belongs to. */
    public String tenantId;
    /** Raised by each change: one made on a customer changed meanwhile is made again. */
    public long version;
    public String salutation;
    public String firstName;
    public String lastName;
    public LocalDate birth;
    public Person.Gender gender;
    public String streetNo;
    public String zip;
    public String city;
    public String region;
    public String country;
    public String billingStreetNo;
    public String billingZip;
    public String billingCity;
    public String billingRegion;
    public String billingCountry;
    public String email;
    public String phone;
    public String notes;
    public String language;
    public List<SubscriptionDocument> subscriptions = new ArrayList<>();
    public List<RequestDocument> requests = new ArrayList<>();
    /** null while the account was never closed, and in what was stored before it could be */
    public ClosureDocument closure;

    /** A subscription of the customer to an article (pass, subscription) of pta-shopping. */
    public static class SubscriptionDocument {
        public String id;
        public String articleId;
        public LocalDate validFrom;
        public LocalDate validTo;
        public Integer quotaMin;
        public Integer quotaMax;
        public int credits;
        /** a free pass; false in what was stored before there were any */
        public boolean offered;
        /** earned by bringing a new client; false in what was stored before there were any */
        public boolean reward;
        /** the sessions it paid for (pta-booking's ids) */
        public List<String> charges = new ArrayList<>();
        /** when something was last heard of each session; none in what was stored before that was noted */
        public Map<String, Instant> heard = new LinkedHashMap<>();
    }

    /** A request of the customer for a subscription article, confirmed by the agency. */
    public static class RequestDocument {
        public String id;
        public String articleId;
        public Instant requestedAt;
        public SubscriptionRequest.Status status;
        public String subscriptionId;
        /** pta-invoicing's order, when bought online */
        public String payment;
    }

    /** An account closed, and possibly opened again since. */
    public static class ClosureDocument {
        public Instant at;
        public Closure.By by;
        public Instant reopenedAt;
        public List<LostDocument> cancelled = new ArrayList<>();
        public boolean bookingTold;
        public boolean trainingTold;
        public boolean mailed;
        public Instant triedAt;
        /** all of them: what is looked for each minute */
        public boolean settled;
        /** null until who they were is erased, and in what was stored before it could be */
        public Instant erasedAt;
        public boolean forgotten;

        static ClosureDocument of(Closure c) {
            if (c == null) return null;
            var document = new ClosureDocument();
            document.at = c.at();
            document.by = c.by();
            document.reopenedAt = c.reopenedAt();
            document.cancelled = c.cancelled().stream().map(LostDocument::of).collect(Collectors.toCollection(ArrayList::new));
            document.bookingTold = c.bookingTold();
            document.trainingTold = c.trainingTold();
            document.mailed = c.mailed();
            document.triedAt = c.triedAt();
            document.settled = c.settled();
            document.erasedAt = c.erasedAt();
            document.forgotten = c.forgotten();
            return document;
        }

        Closure toDomain() {
            return new Closure(at, by, reopenedAt, cancelled.stream().map(LostDocument::toDomain).toList(), bookingTold, trainingTold, mailed, triedAt,
                    erasedAt, forgotten);
        }
    }

    /** A session cancelled with the account. */
    public static class LostDocument {
        public String articleId;
        public String title;
        public LocalDateTime start;
        public LocalDateTime stop;
        public Closure.Given given;

        static LostDocument of(Closure.Lost l) {
            var document = new LostDocument();
            document.articleId = l.article() == null ? null : l.article().toString();
            document.title = l.title();
            document.start = l.start();
            document.stop = l.stop();
            document.given = l.given();
            return document;
        }

        Closure.Lost toDomain() {
            return new Closure.Lost(articleId == null ? null : UUID.fromString(articleId), title, start, stop, given);
        }
    }

    static Bson byCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoCriteria.filter(criteria, MongoCustomerEntity::toDataField, MongoCustomerEntity::toParameter);
    }

    private static Object toParameter(Object value) {
        return switch (value) {
            case CustomerId id -> id.id().toString();
            case UUID id -> id.toString();
            case Name name -> name.content();
            case PhoneNumber phoneNumber -> phoneNumber.number();
            case EmailAddress emailAddress -> emailAddress.address();
            case Person.Birth birth -> birth.date();
            case Enum<?> e -> e.name();
            default -> value;
        };
    }

    private static String toDataField(String name) {
        return switch (name) {
            case "id" -> "_id";
            case "lastName", "firstName", "birth", "gender", "streetNo", "zip", "city", "region", "country", "email", "phone" -> name;
            default -> throw new IllegalArgumentException("Unknown attribute: " + name);
        };
    }

    private Customer someone() {
        return new Customer(
                new CustomerId(UUID.fromString(id)),
                new Person(salutation,
                        new Name(firstName),
                        new Name(lastName),
                        new Person.Birth(birth),
                        gender),
                new PhysicalAddress(streetNo, zip, city, region, country),
                billingZip == null ? null : new PhysicalAddress(billingStreetNo, billingZip, billingCity, billingRegion, billingCountry),
                email == null ? null : new EmailAddress(email),
                phone == null ? null : new PhoneNumber(phone),
                notes);
    }

    Customer toDomain() {
        var customer = firstName == null ? Customer.forgotten(new CustomerId(UUID.fromString(id))) : someone();
        subscriptions.forEach(s -> customer.restore(new Subscription(
                new SubscriptionId(UUID.fromString(s.id)),
                new Validity(s.validFrom, s.validTo),
                s.quotaMin == null && s.quotaMax == null ? null : new Quota(s.quotaMin, s.quotaMax),
                s.credits,
                new ArticleId(UUID.fromString(s.articleId)), s.offered, s.reward).restoreCharges(s.charges, s.heard)));
        requests.stream()
                .sorted(Comparator.comparing((RequestDocument r) -> r.requestedAt))
                .forEach(r -> customer.restore(new SubscriptionRequest(
                        new SubscriptionRequestId(UUID.fromString(r.id)),
                        new ArticleId(UUID.fromString(r.articleId)),
                        r.requestedAt,
                        r.status,
                        r.subscriptionId == null ? null : new SubscriptionId(UUID.fromString(r.subscriptionId)),
                        r.payment)));
        if (closure != null) customer.restore(closure.toDomain());
        if (language != null) customer.modify().speak(language).done();
        // Rehydration is not a creation: drop the CustomerCreated event raised by the constructor.
        customer.domainEvents();
        return customer;
    }

    /** Copies the customer's state, subscriptions and requests. */
    MongoCustomerEntity set(Customer customer) {
        set(customer.id(), customer.state());
        subscriptions = customer.subscriptions().stream().map(s -> {
            var state = s.state();
            var document = new SubscriptionDocument();
            document.id = s.id().id().toString();
            document.articleId = s.articleId().id().toString();
            document.validFrom = state.validity().from();
            document.validTo = state.validity().to();
            document.quotaMin = state.quota() == null ? null : state.quota().min();
            document.quotaMax = state.quota() == null ? null : state.quota().max();
            document.credits = state.credits();
            document.offered = s.offered();
            document.reward = s.reward();
            document.charges = new ArrayList<>(s.charges());
            document.heard = new LinkedHashMap<>(s.heard());
            return document;
        }).collect(Collectors.toCollection(ArrayList::new));
        requests = customer.requests().stream().map(r -> {
            var document = new RequestDocument();
            document.id = r.id().id().toString();
            document.articleId = r.articleId().id().toString();
            document.requestedAt = r.requestedAt();
            document.status = r.status();
            document.subscriptionId = r.subscription() == null ? null : r.subscription().id().toString();
            document.payment = r.payment();
            return document;
        }).collect(Collectors.toCollection(ArrayList::new));
        closure = ClosureDocument.of(customer.closure());
        return this;
    }

    /** Copies the customer's state; subscriptions and requests are left as they are. */
    MongoCustomerEntity set(CustomerId id, Customer.State state) {
        this.id = id.id().toString();
        // none of them: who they were is erased
        var person = state.person();
        salutation = person == null ? null : person.salutation();
        firstName = person == null ? null : person.firstName().content();
        lastName = person == null ? null : person.lastName().content();
        birth = person == null ? null : person.birth().date();
        gender = person == null ? null : person.gender();
        var delivery = state.deliveryAddress();
        streetNo = delivery == null ? null : delivery.streetNo();
        zip = delivery == null ? null : delivery.zip();
        city = delivery == null ? null : delivery.city();
        region = delivery == null ? null : delivery.region();
        country = delivery == null ? null : delivery.country();
        var billing = state.billingAddress();
        billingStreetNo = billing == null ? null : billing.streetNo();
        billingZip = billing == null ? null : billing.zip();
        billingCity = billing == null ? null : billing.city();
        billingRegion = billing == null ? null : billing.region();
        billingCountry = billing == null ? null : billing.country();
        email = state.emailAddress() == null ? null : state.emailAddress().address();
        phone = state.phoneNumber() == null ? null : state.phoneNumber().number();
        notes = state.notes();
        language = state.language();
        return this;
    }
}
