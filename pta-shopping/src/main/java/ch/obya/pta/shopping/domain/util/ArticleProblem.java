package ch.obya.pta.shopping.domain.util;


import ch.obya.pta.common.domain.util.Problem;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum ArticleProblem implements Problem {

    NoCustomer("Article %s does not exist."),
    AlreadyExisting("Article (%s) already exists in the period (%s,%s)."),
    NameMissing("An article has a name."),
    PriceInvalid("A price is given and not negative (%s)."),
    CancellationHoursInvalid("Cancellation hours (%s) must not be negative."),
    AppointmentInvalid("An appointment service needs %s."),
    ProgramInvalid("A programme %s."),
    PackInvalid("A pack of exercises %s."),
    ContentInvalid("%s."),
    MarketInvalid("The price for other businesses (%s) must be positive."),
    LanguageInvalid("A language is given by its two letters, such as fr, not %s.");

    private final String text;
}
