package ch.obya.pta.booking.domain.vo;

import java.util.UUID;

/** The session some equipment was used in, by its class (article) and its title then. */
public record EquipmentUse(UUID session, UUID article, String title) {
}
