package ch.obya.pta.customer.infrastructure.mail;

import java.util.Set;

import ch.obya.pta.customer.application.TeamMail.Role;

/** The words which welcome someone to a business's team, or tell of their second factor, in each of the portals' languages. */
public record TeamTexts(String language, String subject, String welcome, String how, String workspace, String backOffice, String why) {

    static TeamTexts of(String language, String business, Set<Role> roles) {
        var coach = roles.contains(Role.COACH);
        var both = coach && roles.contains(Role.STAFF);
        return switch (language) {
            case "fr" -> new TeamTexts(language, "Vous travaillez maintenant pour %s".formatted(business),
                    (both ? "Vous faites maintenant partie de l’équipe de %s, comme coach et pour la gestion." : coach
                            ? "Vous faites maintenant partie de l’équipe de %s, comme coach."
                            : "Vous faites maintenant partie de l’équipe de %s, pour la gestion.").formatted(business),
                    "Connectez-vous avec cette adresse e-mail et votre mot de passe habituel. Rien ne change pour les autres entreprises avec lesquelles vous travaillez.",
                    "Mon espace coach", "Back-office",
                    "Vous recevez cet e-mail parce que %s vous compte dans son équipe. Ce n’est pas prévu ? Répondez à cet e-mail.".formatted(business));
            case "de" -> new TeamTexts(language, "Sie arbeiten jetzt für %s".formatted(business),
                    (both ? "%s hat Sie als Coach und für die Verwaltung ins Team aufgenommen." : coach ? "%s hat Sie als Coach ins Team aufgenommen."
                            : "%s hat Sie für die Verwaltung ins Team aufgenommen.").formatted(business),
                    "Melden Sie sich mit dieser E-Mail-Adresse und Ihrem gewohnten Passwort an. Für die anderen Unternehmen, mit denen Sie arbeiten, ändert sich nichts.",
                    "Mein Coach-Bereich", "Backoffice",
                    "Sie erhalten diese E-Mail, weil %s Sie ins Team aufgenommen hat. Das war nicht vorgesehen? Antworten Sie auf diese E-Mail.".formatted(business));
            case "es" -> new TeamTexts(language, "Ahora trabajas para %s".formatted(business),
                    (both ? "%s te ha añadido a su equipo, como coach y para la gestión." : coach ? "%s te ha añadido a su equipo, como coach."
                            : "%s te ha añadido a su equipo, para la gestión.").formatted(business),
                    "Inicia sesión con esta dirección de correo y tu contraseña habitual. Nada cambia para las demás empresas con las que trabajas.",
                    "Mi espacio de coach", "Back office",
                    "Recibes este correo porque %s te ha añadido a su equipo. ¿No estaba previsto? Responde a este correo.".formatted(business));
            case "pt" -> new TeamTexts(language, "Agora trabalha para %s".formatted(business),
                    (both ? "Faz agora parte da equipa de %s, como coach e para a gestão." : coach
                            ? "Faz agora parte da equipa de %s, como coach." : "Faz agora parte da equipa de %s, para a gestão.").formatted(business),
                    "Inicie sessão com este endereço de e-mail e a sua palavra-passe habitual. Nada muda para as outras empresas com que trabalha.",
                    "O meu espaço de coach", "Back office",
                    "Recebe este e-mail porque agora faz parte da equipa de %s. Não estava previsto? Responda a este e-mail.".formatted(business));
            default -> new TeamTexts("en", "You now work for %s".formatted(business),
                    (both ? "%s added you to its team, as a coach and for its back office." : coach ? "%s added you to its team, as a coach."
                            : "%s added you to its team, for its back office.").formatted(business),
                    "Sign in with this e-mail address and your usual password. Nothing changes for the other businesses you work with.",
                    "My coach workspace", "Back office",
                    "You receive this e-mail because %s added you to its team. Not expected? Reply to this e-mail.".formatted(business));
        };
    }

    /** Their second factor was removed. */
    static TeamTexts factorRemoved(String language, String business) {
        return switch (language) {
            case "fr" -> removed(language, "Votre second facteur a été retiré",
                    "Le second facteur de votre compte (l’application ou l’appareil demandé après le mot de passe) a été retiré.",
                    "Vous l’aviez demandé ? Connectez-vous avec votre mot de passe, et configurez-en un nouveau. Vous ne l’aviez pas demandé ? Choisissez tout de suite un nouveau mot de passe (« Mot de passe oublié ? » sur la page de connexion) et répondez à cet e-mail.",
                    "Vous recevez cet e-mail parce que vous avez un compte utilisé chez %s.".formatted(business));
            case "de" -> removed(language, "Ihr zweiter Faktor wurde entfernt",
                    "Der zweite Faktor Ihres Kontos (die App oder das Gerät, nach dem Passwort verlangt) wurde entfernt.",
                    "Sie hatten darum gebeten? Melden Sie sich mit Ihrem Passwort an und richten Sie einen neuen ein. Sie hatten nicht darum gebeten? Wählen Sie sofort ein neues Passwort („Passwort vergessen?“ auf der Anmeldeseite) und antworten Sie auf diese E-Mail.",
                    "Sie erhalten diese E-Mail, weil Sie ein Konto haben, das bei %s verwendet wird.".formatted(business));
            case "es" -> removed(language, "Se ha quitado tu segundo factor",
                    "Se ha quitado el segundo factor de tu cuenta (la aplicación o el dispositivo que se pide después de la contraseña).",
                    "¿Lo habías pedido? Inicia sesión con tu contraseña y configura uno nuevo. ¿No lo habías pedido? Elige enseguida una contraseña nueva («¿Has olvidado tu contraseña?» en la página de inicio de sesión) y responde a este correo.",
                    "Recibes este correo porque tienes una cuenta que se usa en %s.".formatted(business));
            case "pt" -> removed(language, "O seu segundo fator foi removido",
                    "O segundo fator da sua conta (a aplicação ou o dispositivo pedido depois da palavra-passe) foi removido.",
                    "Tinha pedido? Inicie sessão com a sua palavra-passe e configure um novo. Não tinha pedido? Escolha já uma nova palavra-passe («Esqueceu-se da palavra-passe?» na página de início de sessão) e responda a este e-mail.",
                    "Recebe este e-mail porque tem uma conta utilizada em %s.".formatted(business));
            default -> removed("en", "Your second factor was removed",
                    "The second factor of your account (the app or the device asked for after the password) was removed.",
                    "You asked for it? Sign in with your password and set up a new one. You did not? Choose a new password at once (\"Forgot password?\" on the sign-in page) and reply to this e-mail.",
                    "You receive this e-mail because you have an account used at %s.".formatted(business));
        };
    }

    private static TeamTexts removed(String language, String subject, String what, String how, String why) {
        return new TeamTexts(language, subject, what, how, null, null, why);
    }
}
