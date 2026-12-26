package ch.obya.pta.booking.infrastructure.web;

import java.time.LocalDateTime;
import java.util.UUID;

import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.Position;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

/**
 * Everything about one session, for its overview.
 *
 * @param articleId         the course (pta-shopping article) the session belongs to
 * @param cancellationHours the course's cancellation deadline in hours, if any (absent too when pta-shopping is unavailable)
 * @param cancellableUntil  until when a booked seat can be cancelled, if a deadline applies
 */
public record SessionDetailsDto(SessionDto session, UUID articleId, InstructorDto instructor, VenueDto venue, String note,
                                Integer cancellationHours, LocalDateTime cancellableUntil) {

    public record InstructorDto(UUID id, String name, String bio) {
        static InstructorDto from(Instructor instructor) {
            return instructor == null ? null : new InstructorDto(instructor.id().id(), instructor.name(), instructor.bio());
        }
    }

    public record VenueDto(UUID id, String name, String address, String accessNotes, String mapUrl, PositionDto position,
                           String country) {
        static VenueDto from(Venue venue) {
            return venue == null ? null : new VenueDto(venue.id().id(), venue.name(), venue.address(), venue.accessNotes(), venue.mapUrl(),
                    PositionDto.from(venue.position()), venue.country());
        }
    }

    /** Where a venue is on the map, in degrees: both or none. */
    public record PositionDto(Double latitude, Double longitude) {
        static PositionDto from(Position position) {
            return position == null ? null : new PositionDto(position.latitude(), position.longitude());
        }

        Position toDomain() {
            ifNullThrow(latitude, CommonProblem.AttributeNotNull.toException("Position.latitude"));
            ifNullThrow(longitude, CommonProblem.AttributeNotNull.toException("Position.longitude"));
            return new Position(latitude, longitude);
        }
    }
}
