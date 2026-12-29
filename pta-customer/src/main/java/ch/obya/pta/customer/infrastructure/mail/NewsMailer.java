package ch.obya.pta.customer.infrastructure.mail;

import java.time.Duration;
import java.time.LocalDateTime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.reactive.ReactiveMailer;
import io.quarkus.qute.CheckedTemplate;
import io.quarkus.qute.TemplateInstance;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.BusinessDirectory.Business;
import ch.obya.pta.customer.application.NewsMail;
import ch.obya.pta.customer.domain.aggregate.News;

/** News of the sessions by e-mail, from the platform's mailbox in the business's name; answers go to the business. */
@ApplicationScoped
public class NewsMailer implements NewsMail {

    private static final Duration PATIENCE = Duration.ofSeconds(20);

    @CheckedTemplate(basePath = "news")
    static class Templates {
        static native TemplateInstance html(NewsTexts texts, String business, String link);

        static native TemplateInstance text(NewsTexts texts, String business, String link);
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
        var texts = NewsTexts.of(letter, name, LocalDateTime.now(News.ZONE));
        var link = site.replace("{host}", business.host()) + "/";
        var mail = Mail.withText(address, plain(texts.subject()), Templates.text(texts, name, link).render())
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
