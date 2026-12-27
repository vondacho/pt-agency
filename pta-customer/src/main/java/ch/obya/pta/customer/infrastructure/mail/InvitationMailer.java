package ch.obya.pta.customer.infrastructure.mail;

import java.time.Duration;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.reactive.ReactiveMailer;
import io.quarkus.qute.CheckedTemplate;
import io.quarkus.qute.TemplateInstance;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.BusinessDirectory.Business;
import ch.obya.pta.customer.application.InvitationMail;
import ch.obya.pta.customer.domain.aggregate.Invitation;

/**
 * Invitations by e-mail, from the platform's mailbox in the business's name; answers go to the business. The link's
 * token is after the {@code #}: browsers send it to no server.
 */
@ApplicationScoped
public class InvitationMailer implements InvitationMail {

    private static final Duration PATIENCE = Duration.ofSeconds(20);

    @CheckedTemplate(basePath = "invitation")
    static class Templates {
        static native TemplateInstance html(InvitationTexts texts, String business, String link);

        static native TemplateInstance text(InvitationTexts texts, String business, String link);
    }

    @Inject
    ReactiveMailer mailer;

    @ConfigProperty(name = "pta.invitation.site")
    String site;

    @ConfigProperty(name = "quarkus.mailer.from")
    String from;

    @Override
    public Uni<Void> send(Invitation invitation, String token, Business business) {
        var name = plain(business.name());
        var texts = InvitationTexts.of(invitation.language(), plain(invitation.inviter().name()), name, (int) Invitation.VALIDITY.toDays());
        var link = site.replace("{host}", business.host()) + "/invitation#" + token;
        var mail = Mail.withText(invitation.address(), texts.subject(), Templates.text(texts, name, link).render())
                .setHtml(Templates.html(texts, name, link).render())
                .setFrom("%s <%s>".formatted(name.replaceAll("[\"<>(),;:@\\\\\\[\\]]", " ").strip(), from));
        if (business.email() != null && !business.email().isBlank()) mail.setReplyTo(business.email());
        return mailer.send(mail).ifNoItem().after(PATIENCE).fail();
    }

    /** On one line: a name goes into the e-mail's headers. */
    private static String plain(String name) {
        return name == null ? "" : name.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
    }
}
