package ch.obya.pta.common.tenant.edge;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

/**
 * The businesses a person works for and their roles in each, as the platform's identity provider tells them: Keycloak
 * organizations, one per business (alias = the business's slug), with groups named after the roles ({@code owner},
 * {@code staff}, {@code coach}). The {@value #CLAIM} claim, asked for with the scope {@value #SCOPE}, reads e.g.
 * <pre>{"francois-marques": {"groups": ["/coach"]}, "luisa-castaneda": {"groups": ["/staff", "/coach"]}}</pre>
 * or, without groups, the list of the businesses' slugs.
 */
public final class Memberships {

    public static final String CLAIM = "organization";
    public static final String SCOPE = "organization:*";
    /**
     * The roles a business gives; nobody has them but through a business: {@code owner} (its money and settings, e.g.
     * its payments), {@code staff} (its back office), {@code coach} (its coach workspace).
     */
    public static final Set<String> BUSINESS_ROLES = Set.of("owner", "staff", "coach");

    private final Map<String, Set<String>> roles;

    private Memberships(Map<String, Set<String>> roles) {
        this.roles = roles;
    }

    public static Memberships none() {
        return new Memberships(Map.of());
    }

    /** From the claim's value (JSON object or array, a map or a collection); none when absent or not understood. */
    public static Memberships of(Object claim) {
        var roles = new LinkedHashMap<String, Set<String>>();
        switch (claim) {
            case JsonObject object -> object.forEach((business, value) -> roles.put(business, groups(value)));
            case JsonArray array -> array.forEach(value -> roles.put(text(value), Set.of()));
            case Map<?, ?> map -> map.forEach((business, value) -> roles.put(String.valueOf(business), groups(value)));
            case Collection<?> list -> list.forEach(value -> roles.put(String.valueOf(value), Set.of()));
            case null, default -> {
            }
        }
        return new Memberships(Map.copyOf(roles));
    }

    /** The businesses (slugs) the person is a member of. */
    public Set<String> businesses() {
        return roles.keySet();
    }

    public boolean member(String business) {
        return roles.containsKey(business);
    }

    /** The person's roles in the business, among {@link #BUSINESS_ROLES}; none when not a member. */
    public Set<String> roles(String business) {
        return roles.getOrDefault(business, Set.of());
    }

    /** The businesses where the person has the role, e.g. every business a coach coaches for. */
    public Set<String> withRole(String role) {
        var found = new LinkedHashSet<String>();
        roles.forEach((business, granted) -> {
            if (granted.contains(role)) found.add(business);
        });
        return found;
    }

    /** "/coach" → coach; a sub-group's last name; only the business roles. */
    private static Set<String> groups(Object value) {
        Object groups = value instanceof JsonObject o ? o.get("groups") : value instanceof Map<?, ?> m ? m.get("groups") : null;
        var names = new LinkedHashSet<String>();
        if (groups instanceof JsonArray array) array.forEach(g -> names.add(role(text(g))));
        else if (groups instanceof Collection<?> list) list.forEach(g -> names.add(role(String.valueOf(g))));
        names.retainAll(BUSINESS_ROLES);
        return Set.copyOf(names);
    }

    private static String role(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String text(JsonValue value) {
        return value instanceof JsonString s ? s.getString() : value.toString();
    }
}
