package ch.obya.pta.customer.infrastructure.mail;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.reactive.ReactiveMailer;
import io.quarkus.qute.CheckedTemplate;
import io.quarkus.qute.TemplateInstance;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.BusinessDirectory.Business;
import ch.obya.pta.customer.application.TeamMail;

/** Welcomes to a business's team, from the platform's mailbox in the business's name; answers go to the business. */
@ApplicationScoped
public class TeamMailer implements TeamMail {

    private static final Duration PATIENCE = Duration.ofSeconds(20);

    /** One of the business's portals, for who works there. */
    public record Link(String label, String url) {
    }

    @CheckedTemplate(basePath = "team")
    static class Templates {
        static native TemplateInstance html(TeamTexts texts, String business, List<Link> links);

        static native TemplateInstance text(TeamTexts texts, String business, List<Link> links);
    }

    @Inject
    ReactiveMailer mailer;

    @ConfigProperty(name = "pta.team.workspace")
    String workspace;

    @ConfigProperty(name = "pta.team.back-office")
    String backOffice;

    @ConfigProperty(name = "quarkus.mailer.from")
    String from;

    @Override
    public Uni<Void> send(String address, Set<Role> roles, Business business) {
        var name = nameOf(business);
        var texts = TeamTexts.of(business.defaultLanguage(), name, roles);
        var links = new ArrayList<Link>();
        // a business without a host of its own there: they sign in where they already do
        if (roles.contains(Role.COACH) && business.workspace() != null) links.add(new Link(texts.workspace(), workspace.replace("{host}", business.workspace())));
        if (roles.contains(Role.STAFF) && business.backOffice() != null) links.add(new Link(texts.backOffice(), backOffice.replace("{host}", business.backOffice())));
        return send(address, texts, name, links, business);
    }

    @Override
    public Uni<Void> factorRemoved(String address, String language, Business business) {
        var name = nameOf(business);
        return send(address, TeamTexts.factorRemoved(language, name), name, List.of(), business);
    }

    private static String nameOf(Business business) {
        return business.name() == null ? "" : business.name().replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
    }

    private Uni<Void> send(String address, TeamTexts texts, String name, List<Link> links, Business business) {
        var mail = Mail.withText(address, texts.subject(), Templates.text(texts, name, links).render())
                .setHtml(Templates.html(texts, name, links).render())
                .setFrom("%s <%s>".formatted(name.replaceAll("[\"<>(),;:@\\\\\\[\\]]", " ").strip(), from));
        if (business.email() != null && !business.email().isBlank()) mail.setReplyTo(business.email());
        return mailer.send(mail).ifNoItem().after(PATIENCE).fail();
    }
}
