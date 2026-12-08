package ch.obya.pta.storage;

import java.util.ArrayList;
import java.util.List;

/**
 * A condition on the documents of a table, besides their business: SQL over the row's columns ({@code id},
 * {@code version}, {@code data} the JSONB document), {@code ?} for each parameter, e.g.
 * {@code Where.of("data->>'name' = ?", name)}. Parameters are always bound, never written into the SQL.
 */
public record Where(String sql, List<Object> parameters) {

    public Where {
        parameters = List.copyOf(parameters);
    }

    /** Every document. */
    public static Where all() {
        return new Where("true", List.of());
    }

    public static Where of(String sql, Object... parameters) {
        return new Where(sql, java.util.Arrays.asList(parameters));
    }

    private static final java.util.Set<String> COMPARISONS = java.util.Set.of("=", "<>", ">", ">=", "<", "<=", "like");

    /**
     * {@code expression} compared to a value: {@code =}, {@code <>}, {@code >}, {@code >=}, {@code <}, {@code <=} or
     * {@code like} ({@code %} any characters, {@code _} one); the expression is the service's, never the caller's.
     */
    public static Where compare(String expression, String comparison, Object value) {
        if (!COMPARISONS.contains(comparison)) throw new IllegalArgumentException("Not a comparison: " + comparison);
        return of(expression + " " + comparison + " ?", value);
    }

    /** All the conditions; none: every document. */
    public static Where every(List<Where> conditions) {
        return conditions.stream().reduce(Where::and).orElse(all());
    }

    /** Both conditions. */
    public Where and(Where other) {
        var all = new ArrayList<>(parameters);
        all.addAll(other.parameters);
        return new Where("(" + sql + ") and (" + other.sql + ")", all);
    }

    /** Any of the conditions; none: no document. */
    public static Where any(List<Where> conditions) {
        if (conditions.isEmpty()) return new Where("false", List.of());
        var sql = new StringBuilder();
        var all = new ArrayList<>();
        for (var c : conditions) {
            if (!sql.isEmpty()) sql.append(" or ");
            sql.append('(').append(c.sql).append(')');
            all.addAll(c.parameters);
        }
        return new Where(sql.toString(), all);
    }

    /** The SQL with {@code $n} placeholders, numbered from {@code first}. */
    String numbered(int first) {
        var out = new StringBuilder();
        var n = first;
        var quoted = false;
        for (char c : sql.toCharArray()) {
            if (c == '\'') quoted = !quoted;
            if (c == '?' && !quoted) out.append('$').append(n++);
            else out.append(c);
        }
        if (n - first != parameters.size()) {
            throw new IllegalArgumentException("%d placeholders for %d parameters: %s".formatted(n - first, parameters.size(), sql));
        }
        return out.toString();
    }
}
