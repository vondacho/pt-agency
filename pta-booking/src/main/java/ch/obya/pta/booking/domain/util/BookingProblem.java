package ch.obya.pta.booking.domain.util;

import ch.obya.pta.common.domain.util.Problem;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum BookingProblem implements Problem {

    NoSession("Session %s does not exist."),
    SessionQuotaReached("Session %s: no more participant allowed, the quota (%d) is reached."),
    SubscriptionQuotaReached("Subscription %s: no more session allowed, the quota (%d) is reached."),
    NoActiveSubscription("No active subscription of participant %s applies to session %s (article %s)."),
    AccountClosed("Participant %s has closed their account, or the business has."),
    FreePassReserved("The free pass of participant %s is reserved by another booking: it can be used once that one is cancelled."),
    SubscriptionStillNotActive("Subscription %s is still not active (%s < %s)"),
    SubscriptionNoMoreActive("Subscription %s is no more active (%s > %s)."),
    NoBooking("Booking on session %s for participant %s does not exist."),
    NoSessionForBooking("Session with booking %s does not exist."),
    TimeSlotInvalid("Week time slot (%s, %s, %s, %s) is not valid."),
    ServiceUnavailable("Service %s is unavailable: %s"),
    QuotaBelowBookings("Session %s: %d seats are booked, the quota (%d) cannot go below."),
    ConcurrentModification("Session %s was changed by another booking, please retry."),
    CancellationClosed("Session %s: bookings can no longer be cancelled (%s hours before the start)."),
    AvailabilityInvalid("The availability needs %s."),
    NotAnAppointment("Article %s is not booked as an appointment."),
    FormatNotOffered("Article %s is not offered %s."),
    TooManyPeople("At most %d people can train together in this service."),
    SlotNotFree("This slot is no longer free: please choose another one."),
    AddressNeeded("A home session needs the address, with its postcode."),
    OutsideHomeArea("Home sessions are not offered at postcode %s."),
    VenueNeeded("A gym session needs the gym."),
    NoAvailability("No coach takes appointments yet."),
    BeingPaid("Session %s is being paid by its client: it can be changed once it is."),
    NotAHold("Session %s is not held for participant %s."),
    AttendanceTooEarly("Session %s has not started yet: who came is told once it has."),
    NotSeated("Participant %s is on the waiting list of session %s: they had no seat."),
    SeriesInvalid("A series needs %s."),
    RatingInvalid("A rating goes from %d to %d."),
    PositionInvalid("The position (latitude %s, longitude %s) is not on the map."),
    CountryInvalid("%s is not a country: two capital letters are needed, e.g. CH."),
    EquipmentInvalid("Equipment: %s."),
    NotEnoughEquipment("%s: there are only %d there."),
    EquipmentHasHistory("Something happened to this equipment already: it can be archived, not removed."),
    EquipmentReportSettled("This report is settled already."),
    EquipmentBusy("This equipment is being changed by someone else, please retry."),
    WordInvalid("The word to the clients is not valid: %s."),
    AccountTaken("Instructor %s already is the platform account %s in this business."),
    InstructorHasAccount("Instructor %s already has a platform account in this business.");

    private final String text;
}
