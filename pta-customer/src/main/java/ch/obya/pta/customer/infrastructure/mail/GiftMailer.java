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
import ch.obya.pta.customer.application.GiftMail;
import ch.obya.pta.customer.domain.aggregate.Gift;

/**
 * Gifts by e-mail, from the platform's mailbox in the business's name; answers go to the business. The link's
 * token is after the {@code #}: browsers send it to no server.
 */
@ApplicationScoped
public class GiftMailer implements GiftMail {

    private static final Duration PATIENCE = Duration.ofSeconds(20);

    @CheckedTemplate(basePath = "gift")
    static class Templates {
        static native TemplateInstance html(GiftTexts texts, String business, String message, String link);

        static native TemplateInstance text(GiftTexts texts, String business, String message, String link);
    }

    @Inject
    ReactiveMailer mailer;

    @ConfigProperty(name = "pta.invitation.site")
    String site;

    @ConfigProperty(name = "quarkus.mailer.from")
    String from;

    @Override
    public Uni<Void> send(Gift gift, String token, Business business) {
        var name = plain(business.name());
        var texts = GiftTexts.of(gift, plain(gift.giver().name()), name);
        var link = site.replace("{host}", business.host()) + "/gift#" + token;
        var mail = Mail.withText(gift.address(), texts.subject(), Templates.text(texts, name, gift.message(), link).render())
                .setHtml(Templates.html(texts, name, gift.message(), link).render())
                .setFrom("%s <%s>".formatted(name.replaceAll("[\"<>(),;:@\\\\\\[\\]]", " ").strip(), from));
        if (business.email() != null && !business.email().isBlank()) mail.setReplyTo(business.email());
        return mailer.send(mail).ifNoItem().after(PATIENCE).fail();
    }

    /** On one line: a name goes into the e-mail's headers. */
    private static String plain(String name) {
        return name == null ? "" : name.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
    }
}
