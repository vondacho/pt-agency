package ch.obya.pta.shopping.infrastructure.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;

import ch.obya.pta.common.util.search.AttributeFilter;

/** Attribute filters as a MongoDB filter: every filter must match (several on one attribute make a range). */
final class MongoCriteria {

    private MongoCriteria() {
    }

    /**
     * @param field     the document field of an attribute; fails for an unknown attribute
     * @param parameter the stored value of an attribute's value
     */
    static Bson filter(Map<String, List<AttributeFilter>> criteria, Function<String, String> field, Function<Object, Object> parameter) {
        var filters = new ArrayList<Bson>();
        criteria.forEach((name, list) -> list.forEach(f -> filters.add(filter(field.apply(name), f.operator(), parameter.apply(f.value())))));
        return filters.isEmpty() ? Filters.empty() : Filters.and(filters);
    }

    private static Bson filter(String field, AttributeFilter.Operator operator, Object value) {
        return switch (operator) {
            case EQUALS -> Filters.eq(field, value);
            case NOT_EQUALS -> Filters.ne(field, value);
            case GREATER_THAN -> Filters.gt(field, value);
            case GREATER_THAN_EQUALS -> Filters.gte(field, value);
            case LESS_THAN -> Filters.lt(field, value);
            case LESS_THAN_EQUALS -> Filters.lte(field, value);
            case LIKE -> Filters.regex(field, likeToRegex(String.valueOf(value)));
        };
    }

    /** A SQL LIKE pattern ({@code %} any characters, {@code _} one character) as an anchored regular expression. */
    static Pattern likeToRegex(String like) {
        var regex = new StringBuilder("^");
        var literal = new StringBuilder();
        for (char c : like.toCharArray()) {
            if (c == '%' || c == '_') {
                if (!literal.isEmpty()) regex.append(Pattern.quote(literal.toString()));
                literal.setLength(0);
                regex.append(c == '%' ? ".*" : ".");
            } else {
                literal.append(c);
            }
        }
        if (!literal.isEmpty()) regex.append(Pattern.quote(literal.toString()));
        return Pattern.compile(regex.append('$').toString(), Pattern.DOTALL);
    }
}
