package ch.obya.pta.booking.infrastructure.data;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument;

import static org.assertj.core.api.Assertions.assertThat;

class EquipmentDocumentTest {

    @Test
    void one_stored_before_it_had_labels_prices_or_maintenance_is_still_read() {
        var e = JsonMapper.builder().build().readValue("""
                {"name":"Mats","archived":false,"stock":[{"health":"GOOD","quantity":3}]}""", EquipmentDocument.class)
                .toDomain("80000000-0000-0000-0000-000000000001");
        assertThat(e.total()).isEqualTo(3);
        assertThat(e.without()).isEqualTo(3);
        assertThat(e.labelled()).isFalse();
        assertThat(e.maintenanceDue()).isNull();
    }
}
