package ch.obya.pta.customer.infrastructure.mail;

/** An invitation's words, in each of the portals' languages. */
public record InvitationTexts(String language, String subject, String invites, String offer, String register, String validity,
                              String why) {

    static InvitationTexts of(String language, String inviter, String business, int days) {
        return switch (language) {
            case "fr" -> new InvitationTexts(language, "%s vous invite chez %s".formatted(inviter, business),
                    "%s vous invite à découvrir %s.".formatted(inviter, business),
                    "Votre première séance est offerte : créez votre compte et choisissez-la.",
                    "Créer mon compte",
                    "Ce lien vous est destiné : il fonctionne une seule fois, pendant %d jours. La séance est à prendre dans le mois qui suit votre inscription.".formatted(days),
                    "Vous recevez cet e-mail parce que %s nous a donné votre adresse pour vous inviter. Si cela ne vous intéresse pas, ignorez-le : nous effacerons votre adresse.".formatted(inviter));
            case "de" -> new InvitationTexts(language, "%s lädt Sie zu %s ein".formatted(inviter, business),
                    "%s lädt Sie ein, %s kennenzulernen.".formatted(inviter, business),
                    "Ihr erstes Training ist gratis: Erstellen Sie Ihr Konto und wählen Sie es aus.",
                    "Konto erstellen",
                    "Dieser Link ist für Sie: Er funktioniert ein einziges Mal, während %d Tagen. Das Training ist innerhalb eines Monats nach Ihrer Registrierung einzulösen.".formatted(days),
                    "Sie erhalten diese E-Mail, weil %s uns Ihre Adresse für diese Einladung gegeben hat. Kein Interesse? Dann ignorieren Sie sie: Wir löschen Ihre Adresse.".formatted(inviter));
            case "es" -> new InvitationTexts(language, "%s te invita a %s".formatted(inviter, business),
                    "%s te invita a descubrir %s.".formatted(inviter, business),
                    "Tu primera sesión es gratis: crea tu cuenta y elígela.",
                    "Crear mi cuenta",
                    "Este enlace es para ti: funciona una sola vez, durante %d días. La sesión debe tomarse en el mes siguiente a tu registro.".formatted(days),
                    "Recibes este correo porque %s nos dio tu dirección para invitarte. Si no te interesa, ignóralo: borraremos tu dirección.".formatted(inviter));
            case "pt" -> new InvitationTexts(language, "Convite de %s para %s".formatted(inviter, business),
                    "%s convida-o(a) a descobrir %s.".formatted(inviter, business),
                    "A sua primeira sessão é gratuita: crie a sua conta e escolha-a.",
                    "Criar a minha conta",
                    "Esta ligação é para si: funciona uma única vez, durante %d dias. A sessão deve ser feita no mês seguinte ao seu registo.".formatted(days),
                    "Recebe este e-mail porque %s nos deu o seu endereço para o(a) convidar. Se não lhe interessa, ignore-o: apagaremos o seu endereço.".formatted(inviter));
            default -> new InvitationTexts("en", "%s invites you to %s".formatted(inviter, business),
                    "%s invites you to discover %s.".formatted(inviter, business),
                    "Your first session is free: create your account and choose it.",
                    "Create my account",
                    "This link is for you: it works once, for %d days. The session is to be taken within a month of your registration.".formatted(days),
                    "You receive this e-mail because %s gave us your address to invite you. Not interested? Ignore it: we will delete your address.".formatted(inviter));
        };
    }
}
