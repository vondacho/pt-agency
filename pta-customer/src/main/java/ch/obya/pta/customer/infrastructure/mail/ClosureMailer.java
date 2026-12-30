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
import ch.obya.pta.customer.application.ClosureMail;

/** An account's closing by e-mail, from the platform's mailbox in the business's name; answers go to the business. */
@ApplicationScoped
public class ClosureMailer implements ClosureMail {

    private static final Duration PATIENCE = Duration.ofSeconds(20);

    @CheckedTemplate(basePath = "closure")
    static class Templates {
        static native TemplateInstance html(ClosureTexts texts, String business, String link);

        static native TemplateInstance text(ClosureTexts texts, String business, String link);
    }

    @Inject
    ReactiveMailer mailer;

    @ConfigProperty(name = "pta.invitation.site")
    String site;

    @ConfigProperty(name = "quarkus.mailer.from")
    String from;

    @Override
    public Uni<Void> send(Letter letter, String address, Business business) {
        var name = plain(business.name());
        var texts = ClosureTexts.of(letter, name);
        var link = site.replace("{host}", business.host()) + "/";
        var mail = Mail.withText(address, texts.subject(), Templates.text(texts, name, link).render())
                .setHtml(Templates.html(texts, name, link).render())
                .setFrom("%s <%s>".formatted(name.replaceAll("[\"<>(),;:@\\\\\\[\\]]", " ").strip(), from));
        if (business.email() != null && !business.email().isBlank()) mail.setReplyTo(business.email());
        return mailer.send(mail).ifNoItem().after(PATIENCE).fail();
    }

    /** On one line: it goes into the e-mail's headers. */
    private static String plain(String text) {
        return text == null ? "" : text.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
    }
}
