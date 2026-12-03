package ch.obya.pta.common.tenant;

import java.util.regex.Pattern;

/**
 * A business on the platform (a coach, a studio), named by an immutable slug such as {@code francois-marques}.
 * Every record, request and message of a service belongs to exactly one tenant.
 */
public record TenantId(String value) {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");

    public TenantId {
        if (value == null || !SLUG.matcher(value).matches()) {
            throw new IllegalArgumentException("Tenant %s is not a valid slug.".formatted(value));
        }
    }

    public static TenantId of(String value) {
        return new TenantId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
