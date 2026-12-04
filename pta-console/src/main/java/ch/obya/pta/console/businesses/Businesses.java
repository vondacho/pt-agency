package ch.obya.pta.console.businesses;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.console.Problems;
import ch.obya.pta.console.keycloak.KeycloakAdmin;
import ch.obya.pta.console.keycloak.KeycloakAdmin.Group;
import ch.obya.pta.console.keycloak.KeycloakAdmin.Organization;
import ch.obya.pta.console.keycloak.KeycloakAdmin.User;

/**
 * The platform's businesses, as its operator runs them: each registered in pta-tenant (name, currency, status, offer,
 * the hosts of its portals) and with its sign-in in Keycloak: an organization whose alias is its slug and whose groups
 * are the roles it gives ({@link #ROLES}), its people its members.
 */
@ApplicationScoped
public class Businesses {

    private static final Logger LOG = Logger.getLogger(Businesses.class);

    /** The roles a business gives, as its organization's groups. */
    public static final List<String> ROLES = List.of("owner", "staff", "coach");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    static final String TENANT_UNAVAILABLE = "The registry of businesses is temporarily unavailable.";
    static final String SIGN_IN_UNAVAILABLE = "The sign-in service is temporarily unavailable.";

    public record Host(String host, String portal) {
    }

    /**
     * A business in the list: whether its sign-in (organization) exists.
     *
     * @param languages the languages its portals speak (its brand's), in the order of their switch; none: all
     */
    public record Summary(String id, String name, String status, String currency, List<String> offerings,
                         List<Host> hosts, boolean signIn, List<String> languages, String defaultLanguage) {
    }

    /** Someone working for the business, with their roles in it; pending: has not confirmed their e-mail yet (invited). */
    public record Person(String id, String email, String firstName, String lastName, List<String> roles,
                         boolean pending) {
    }

    public record Business(String id, String name, String status, String currency, List<String> offerings,
                           List<Host> hosts, boolean signIn, List<String> languages, String defaultLanguage,
                           List<Person> people) {
    }

    /**
     * What the operator sets; the rest of the registration (the brand's words and pictures) is kept.
     *
     * @param languages       the languages its portals speak, among fr, en, de, es, pt
     * @param defaultLanguage one of them, for a visitor whose browser speaks none
     */
    public record Input(String name, String status, String currency, List<String> offerings, List<Host> hosts,
                        List<String> languages, String defaultLanguage) {
    }

    /** The languages the portals speak. */
    public static final List<String> LANGUAGES = List.of("fr", "en", "de", "es", "pt");

    /** @param roles the person's roles in the business; none: they no longer work for it */
    public record PersonInput(String email, String firstName, String lastName, List<String> roles) {
    }

    @Inject
    @RestClient
    TenantClient tenants;

    @Inject
    KeycloakAdmin keycloak;

    @Inject
    ObjectMapper json;

    /** The address of a business's customer site, from its host: {@code {host}} replaced, e.g. https://{host}. */
    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "pta.console.customer-site", defaultValue = "https://{host}")
    String customerSite;

    public Uni<List<Summary>> all() {
        return tenants.all().onFailure().transform(f -> Problems.relay(f, TENANT_UNAVAILABLE))
                .flatMap(list -> organizations().map(orgs -> list.stream()
                        .map(t -> summary(t, orgs.containsKey(t.path("id").asText())))
                        .sorted(Comparator.comparing(Summary::name, String.CASE_INSENSITIVE_ORDER)).toList()));
    }

    public Uni<Business> one(String id) {
        return tenants.one(id).onFailure().transform(f -> Problems.relay(f, TENANT_UNAVAILABLE))
                .flatMap(t -> organization(id).flatMap(org -> (org.isEmpty() ? Uni.createFrom().item(List.<Person>of()) : people(org.get()))
                        .map(people -> {
                            var s = summary(t, org.isPresent());
                            return new Business(s.id(), s.name(), s.status(), s.currency(), s.offerings(), s.hosts(),
                                    s.signIn(), s.languages(), s.defaultLanguage(), people);
                        })));
    }

    /**
     * Registers the business (or changes it) in pta-tenant, keeping what the console does not edit, then makes sure
     * its sign-in exists: its organization, named and with the domains of its hosts, and the groups of its roles.
     */
    public Uni<Business> save(String id, Input input) {
        if (input == null || input.name() == null || input.name().isBlank()) {
            return Uni.createFrom().failure(Problems.problem(400, "The business needs a name."));
        }
        if (input.languages() != null) {
            var unknown = input.languages().stream().filter(l -> !LANGUAGES.contains(l)).toList();
            if (input.languages().isEmpty() || !unknown.isEmpty()) {
                return Uni.createFrom().failure(Problems.problem(400, "The portals speak some of %s.".formatted(LANGUAGES)));
            }
            if (input.defaultLanguage() != null && !input.languages().contains(input.defaultLanguage())) {
                return Uni.createFrom().failure(Problems.problem(400, "The default language must be one of the business's."));
            }
        }
        return tenants.one(id)
                .onFailure(Businesses::notFound).recoverWithItem(() -> json.createObjectNode().put("id", id))
                .onFailure().transform(f -> Problems.relay(f, TENANT_UNAVAILABLE))
                .flatMap(existing -> {
                    var tenant = existing.deepCopy();
                    tenant.put("name", input.name().strip());
                    if (input.status() != null) tenant.put("status", input.status());
                    if (input.currency() != null) tenant.put("currency", input.currency().strip().toUpperCase(java.util.Locale.ROOT));
                    if (input.offerings() != null) tenant.set("offerings", json.valueToTree(input.offerings()));
                    if (input.hosts() != null) tenant.set("hosts", json.valueToTree(input.hosts().stream()
                            .filter(h -> h.host() != null && !h.host().isBlank()).toList()));
                    if (input.languages() != null) {
                        var brand = tenant.get("brand") instanceof ObjectNode b ? b : tenant.putObject("brand");
                        brand.set("languages", json.valueToTree(input.languages()));
                        brand.put("defaultLanguage", input.defaultLanguage() != null ? input.defaultLanguage() : input.languages().getFirst());
                    }
                    return tenants.put(id, tenant).onFailure().transform(f -> Problems.relay(f, TENANT_UNAVAILABLE));
                })
                .flatMap(saved -> signIn(id, saved.path("name").asText(), hosts(saved), brandOf(saved)))
                .flatMap(org -> one(id));
    }

    /**
     * Gives the person the roles in the business (none: removes them from it). Someone the platform does not know gets
     * an account, and an e-mail to choose their password; who signs in already keeps their account.
     */
    public Uni<Business> person(String id, PersonInput input) {
        if (input == null || input.email() == null || !EMAIL.matcher(input.email().strip()).matches()) {
            return Uni.createFrom().failure(Problems.problem(400, "An e-mail address is required."));
        }
        var roles = input.roles() == null ? List.<String>of() : input.roles();
        var unknown = roles.stream().filter(r -> !ROLES.contains(r)).toList();
        if (!unknown.isEmpty()) {
            return Uni.createFrom().failure(Problems.problem(400, "Unknown roles %s: a business gives %s.".formatted(unknown, ROLES)));
        }
        var email = input.email().strip().toLowerCase(java.util.Locale.ROOT);
        return tenants.one(id).onFailure().transform(f -> Problems.relay(f, TENANT_UNAVAILABLE))
                .flatMap(t -> signIn(id, t.path("name").asText(), hosts(t), brandOf(t)))
                .flatMap(org -> keycloak.call((api, auth) -> api.usersByEmail(auth, keycloak.realm(), email, true)
                                .flatMap(found -> !found.isEmpty() ? Uni.createFrom().item(found.getFirst().id())
                                        : roles.isEmpty() ? Uni.createFrom().nullItem() : invite(api, auth, email, input))
                                .flatMap(user -> user == null ? Uni.createFrom().voidItem() : assign(api, auth, org, user, roles)))
                        .onFailure().transform(f -> Problems.relay(f, SIGN_IN_UNAVAILABLE)))
                .flatMap(done -> one(id));
    }

    private Uni<String> invite(KeycloakAdmin.Api api, String auth, String email, PersonInput input) {
        var user = new User(null, email, email, blankToNull(input.firstName()), blankToNull(input.lastName()), true, false,
                List.of("VERIFY_EMAIL", "UPDATE_PASSWORD"));
        return api.createUser(auth, keycloak.realm(), user).map(KeycloakAdmin::createdId)
                .call(created -> api.actionsEmail(auth, keycloak.realm(), created, List.of("VERIFY_EMAIL", "UPDATE_PASSWORD"))
                        .onFailure().recoverWithUni(f -> {
                            LOG.warnf("no invitation e-mail to %s: %s", email, f.toString());
                            return Uni.createFrom().voidItem();
                        }))
                .invoke(created -> LOG.infof("account %s created for %s", created, email));
    }

    /** The person's groups follow the roles; no role: no longer a member. */
    private Uni<Void> assign(KeycloakAdmin.Api api, String auth, Organization org, String user, List<String> roles) {
        var realm = keycloak.realm();
        if (roles.isEmpty()) {
            return api.removeMember(auth, realm, org.id(), user).onFailure(Businesses::notFound).recoverWithNull().replaceWithVoid();
        }
        return api.members(auth, realm, org.id(), 1000)
                .flatMap(members -> members.stream().anyMatch(m -> m.id().equals(user)) ? Uni.createFrom().voidItem()
                        : api.addMember(auth, realm, org.id(), user))
                .flatMap(x -> api.groups(auth, realm, org.id()))
                .flatMap(groups -> Multi.createFrom().iterable(groups)
                        .filter(g -> ROLES.contains(g.name()))
                        .onItem().transformToUniAndConcatenate(g -> roles.contains(g.name())
                                ? api.joinGroup(auth, realm, org.id(), g.id(), user)
                                : api.leaveGroup(auth, realm, org.id(), g.id(), user).onFailure(Businesses::notFound).recoverWithNull())
                        .collect().last().replaceWithVoid());
    }

    /**
     * What its sign-in pages draw the business with, as its organization's attributes: the address of its customer site
     * (ptaSite: its logo, colours and the way back) and the languages of its site (ptaLanguages).
     */
    Map<String, List<String>> brandOf(ObjectNode tenant) {
        var attributes = new java.util.TreeMap<String, List<String>>();
        for (var h : tenant.path("hosts")) {
            if ("WWW".equals(h.path("portal").asText()) && !h.path("host").asText().equals("localhost")) {
                attributes.put("ptaSite", List.of(customerSite.replace("{host}", h.path("host").asText())));
                break;
            }
        }
        var languages = new ArrayList<String>();
        tenant.path("brand").path("languages").forEach(l -> languages.add(l.asText()));
        if (!languages.isEmpty()) attributes.put("ptaLanguages", languages);
        return attributes;
    }

    /** The business's organization, created or brought up to date, with the groups of its roles. */
    Uni<Organization> signIn(String id, String name, List<String> domains, Map<String, List<String>> attributes) {
        return keycloak.call((api, auth) -> organization(api, auth, id).flatMap(found -> {
                    var wanted = new Organization(found.map(Organization::id).orElse(null), name, id, true,
                            "The business " + id, domains.stream().map(KeycloakAdmin.Domain::new).toList(), attributes);
                    if (found.isEmpty()) {
                        return api.createOrganization(auth, keycloak.realm(), wanted)
                                .map(r -> new Organization(KeycloakAdmin.createdId(r), name, id, true, wanted.description(),
                                        wanted.domains(), attributes))
                                .invoke(o -> LOG.infof("organization %s created for business %s", o.id(), id));
                    }
                    var org = found.get();
                    var same = name.equals(org.name()) && domainNames(org).equals(new TreeSet<>(domains))
                            && attributes.equals(org.attributes() == null ? Map.of() : new java.util.TreeMap<>(org.attributes()));
                    return same ? Uni.createFrom().item(org)
                            : api.updateOrganization(auth, keycloak.realm(), org.id(), wanted).replaceWith(wanted);
                })
                .flatMap(org -> api.groups(auth, keycloak.realm(), org.id())
                        .flatMap(groups -> Multi.createFrom().iterable(ROLES)
                                .filter(role -> groups.stream().noneMatch(g -> role.equals(g.name())))
                                .onItem().transformToUniAndConcatenate(role -> api.createGroup(auth, keycloak.realm(), org.id(), new Group(null, role)))
                                .collect().asList())
                        .replaceWith(org)))
                .onFailure().transform(f -> Problems.relay(f, SIGN_IN_UNAVAILABLE));
    }

    private Uni<List<Person>> people(Organization org) {
        return keycloak.call((api, auth) -> api.members(auth, keycloak.realm(), org.id(), 1000)
                        .flatMap(members -> api.groups(auth, keycloak.realm(), org.id())
                                .flatMap(groups -> Multi.createFrom().iterable(groups)
                                        .filter(g -> ROLES.contains(g.name()))
                                        .onItem().transformToUniAndConcatenate(g -> api.groupMembers(auth, keycloak.realm(), org.id(), g.id(), 1000)
                                                .map(users -> Map.entry(g.name(), users.stream().map(User::id).collect(Collectors.toSet()))))
                                        .collect().asList())
                                .map(byRole -> members.stream().map(m -> new Person(m.id(), m.email(), m.firstName(), m.lastName(),
                                                ROLES.stream().filter(r -> byRole.stream().anyMatch(e -> e.getKey().equals(r) && e.getValue().contains(m.id()))).toList(),
                                                Boolean.FALSE.equals(m.emailVerified())
                                                        || m.requiredActions() != null && !m.requiredActions().isEmpty()))
                                        .sorted(Comparator.comparing((Person p) -> p.email() == null ? "" : p.email())).toList())))
                .onFailure().transform(f -> Problems.relay(f, SIGN_IN_UNAVAILABLE));
    }

    private Uni<Map<String, Organization>> organizations() {
        return keycloak.call((api, auth) -> api.organizations(auth, keycloak.realm(), 0, 1000, false))
                .map(list -> list.stream().collect(Collectors.toMap(Organization::alias, o -> o, (a, b) -> a)))
                .onFailure().transform(f -> Problems.relay(f, SIGN_IN_UNAVAILABLE));
    }

    private Uni<Optional<Organization>> organization(String id) {
        return organizations().map(orgs -> Optional.ofNullable(orgs.get(id)));
    }

    private Uni<Optional<Organization>> organization(KeycloakAdmin.Api api, String auth, String id) {
        return api.organizations(auth, keycloak.realm(), 0, 1000, false)
                .map(list -> list.stream().filter(o -> id.equals(o.alias())).findFirst());
    }

    private static Set<String> domainNames(Organization org) {
        return org.domains() == null ? Set.of() : org.domains().stream().map(KeycloakAdmin.Domain::name).collect(Collectors.toCollection(TreeSet::new));
    }

    /** The business's hosts, as the domains of its organization (a host of another business is refused by pta-tenant). */
    private static List<String> hosts(ObjectNode tenant) {
        var hosts = new LinkedHashSet<String>();
        tenant.path("hosts").forEach(h -> {
            var host = h.path("host").asText("");
            if (!host.isBlank() && !host.equals("localhost") && host.contains(".")) hosts.add(host);
        });
        return new ArrayList<>(hosts);
    }

    private Summary summary(ObjectNode t, boolean signIn) {
        var offerings = new ArrayList<String>();
        t.path("offerings").forEach(o -> offerings.add(o.asText()));
        offerings.sort(null);
        var hosts = new ArrayList<Host>();
        t.path("hosts").forEach(h -> hosts.add(new Host(h.path("host").asText(), h.path("portal").asText())));
        var languages = new ArrayList<String>();
        t.path("brand").path("languages").forEach(l -> languages.add(l.asText()));
        return new Summary(t.path("id").asText(), t.path("name").asText(), t.path("status").asText("ACTIVE"),
                t.path("currency").asText(null), offerings, hosts, signIn, languages,
                t.path("brand").path("defaultLanguage").asText(null));
    }

    private static boolean notFound(Throwable f) {
        return f instanceof WebApplicationException e && e.getResponse().getStatus() == 404;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
