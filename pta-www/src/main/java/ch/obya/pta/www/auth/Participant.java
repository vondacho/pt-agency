package ch.obya.pta.www.auth;

import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import ch.obya.pta.common.tenant.TenantContext;

import io.quarkus.security.identity.SecurityIdentity;

import ch.obya.pta.www.Problems;

/**
 * The signed-in participant. One account signs in to every business of the platform, and is a participant (a
 * pta-customer customer) of each business on its own: the {@value #CUSTOMERS} claim of their token lists them as
 * {@code business/customer id}, set by the identity provider; it never comes from the request itself. An account
 * linked before the platform has its customer of the business {@code pta.tenant.legacy} in the {@value #CUSTOMER_ID}
 * claim.
 */
@RequestScoped
public class Participant {

    static final String CUSTOMER_ID = "customer_id";
    public static final String CUSTOMERS = "customers";

    @Inject
    SecurityIdentity identity;

    @Inject
    TenantContext tenant;

    /** The business whose customers were linked by {@value #CUSTOMER_ID} before the platform; none: no such account. */
    @ConfigProperty(name = "pta.tenant.legacy")
    Optional<String> legacy;

    /**
     * Required on state-changing requests. A cross-site page cannot send a custom header without a CORS preflight,
     * which pta-www never grants: together with the Lax session cookie, this protects the participant's data from CSRF.
     */
    public static final String REQUEST_HEADER = "X-PTA-Request";

    public boolean signedIn() {
        return !identity.isAnonymous();
    }

    /**
     * The signed-in participant's id: 401 when anonymous, 403 when the account is not linked to a participant.
     */
    public UUID requireLinked() {
        if (!signedIn()) {
            throw Problems.problem(401, "Please sign in.");
        }
        return id().orElseThrow(() ->
                Problems.problem(403, "Your account is not linked to a participant yet. Please contact the agency."));
    }

    /** {@link #requireLinked()} for a state-changing request, which must come from the SPA. */
    public UUID requireLinked(String requestHeader) {
        var participant = requireLinked();
        if (!"1".equals(requestHeader)) {
            throw Problems.problem(403, "Missing " + REQUEST_HEADER + " header.");
        }
        return participant;
    }

    /** Participant id in the request's business, when the account is linked to one of its customers. */
    public Optional<UUID> id() {
        if (!signedIn() || !(identity.getPrincipal() instanceof JsonWebToken token)) {
            return Optional.empty();
        }
        var business = tenant.current().value();
        var prefix = business + "/";
        var linked = values(token.getClaim(CUSTOMERS)).stream()
                .filter(v -> v.startsWith(prefix))
                .map(v -> v.substring(prefix.length()))
                .findFirst()
                .flatMap(Participant::toUuid);
        if (linked.isPresent() || legacy.map(String::strip).filter(business::equals).isEmpty()) return linked;
        return Optional.ofNullable(token.<Object>getClaim(CUSTOMER_ID))
                .map(Object::toString)
                .map(String::trim)
                .flatMap(Participant::toUuid);
    }

    /** A claim's values: a JSON array, or a single one. */
    private static java.util.List<String> values(Object claim) {
        if (claim == null) return java.util.List.of();
        if (claim instanceof jakarta.json.JsonArray array) {
            return array.stream().map(v -> v instanceof jakarta.json.JsonString s ? s.getString() : v.toString())
                    .map(String::trim).toList();
        }
        if (claim instanceof java.util.Collection<?> list) return list.stream().map(String::valueOf).map(String::trim).toList();
        return java.util.List.of(claim.toString().replace("\"", "").trim());
    }

    /** The account's id at the identity provider (the token's subject). */
    public String accountId() {
        return identity.getPrincipal() instanceof JsonWebToken token ? token.getSubject() : null;
    }

    /** The account's e-mail address, as the identity provider has it. */
    public Optional<String> email() {
        return identity.getPrincipal() instanceof JsonWebToken token
                ? Optional.ofNullable(token.<Object>getClaim("email")).map(Object::toString).map(String::trim).filter(e -> !e.isEmpty())
                : Optional.empty();
    }

    /** Whether the identity provider checked the account's e-mail address (the participant followed its link). */
    public boolean emailVerified() {
        if (!(identity.getPrincipal() instanceof JsonWebToken token)) return false;
        var verified = token.<Object>getClaim("email_verified");
        return verified != null && Boolean.parseBoolean(verified.toString());
    }

    /** The name the identity provider has, for a new participant: first and last name. */
    public Optional<String[]> names() {
        if (!(identity.getPrincipal() instanceof JsonWebToken token)) return Optional.empty();
        var given = token.<Object>getClaim("given_name");
        var family = token.<Object>getClaim("family_name");
        return given == null || family == null ? Optional.empty() : Optional.of(new String[]{given.toString(), family.toString()});
    }

    /** First name, or the user name when the token has none. */
    public String displayName() {
        if (identity.getPrincipal() instanceof JsonWebToken token) {
            var given = token.<Object>getClaim("given_name");
            if (given != null) return given.toString();
            var preferred = token.<Object>getClaim("preferred_username");
            if (preferred != null) return preferred.toString();
        }
        return identity.getPrincipal().getName();
    }

    private static Optional<UUID> toUuid(String value) {
        try {
            return Optional.of(UUID.fromString(value.replace("\"", "")));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
