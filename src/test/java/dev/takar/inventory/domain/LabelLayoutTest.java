package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class LabelLayoutTest {

    @Test
    void a4ThreeByEightHas24PerPageAndPagesRoundUp() {
        var layout = LabelLayout.a4ThreeByEight();
        assertThat(layout.perPage()).isEqualTo(24);
        assertThat(layout.pagesNeeded(0)).isEqualTo(0);
        assertThat(layout.pagesNeeded(1)).isEqualTo(1);
        assertThat(layout.pagesNeeded(24)).isEqualTo(1);
        assertThat(layout.pagesNeeded(25)).isEqualTo(2);
    }

    @Test
    void slotsFillRowWiseThenNextPageAndStayInsidePage() {
        var layout = LabelLayout.a4ThreeByEight();
        var s0 = layout.slot(0);
        var s1 = layout.slot(1);
        var s3 = layout.slot(3);
        var s24 = layout.slot(24);

        assertThat(s0.col()).isEqualTo(0);
        assertThat(s1.col()).isEqualTo(1);
        assertThat(s3.row()).isEqualTo(1);
        assertThat(s3.col()).isEqualTo(0);
        assertThat(s24.page()).isEqualTo(1);
        assertThat(s24.row()).isEqualTo(0);

        assertThat(s1.x()).as("moves right").isGreaterThan(s0.x());
        assertThat(s3.y()).as("moves down (PDF y grows upward)").isLessThan(s0.y());

        for (var s : layout.slots(48)) {
            assertThat(s.x()).isGreaterThanOrEqualTo(0);
            assertThat(s.y()).isGreaterThanOrEqualTo(0);
            assertThat(s.x() + s.width()).isLessThanOrEqualTo(layout.pageWidth() + 1e-6);
            assertThat(s.y() + s.height()).isLessThanOrEqualTo(layout.pageHeight() + 1e-6);
        }
    }

    @Test
    void slotsNeverOverlap() {
        var layout = LabelLayout.a4ThreeByEight();
        List<LabelLayout.Slot> all = layout.slots(24);
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                var a = all.get(i);
                var b = all.get(j);
                boolean sepX = a.x() + a.width() <= b.x() + 1e-6 || b.x() + b.width() <= a.x() + 1e-6;
                boolean sepY = a.y() + a.height() <= b.y() + 1e-6 || b.y() + b.height() <= a.y() + 1e-6;
                assertThat(sepX || sepY)
                        .as("labels %d and %d must not overlap", i, j)
                        .isTrue();
            }
        }
    }

    @Test
    void layoutValidation() {
        assertThatThrownBy(() -> new LabelLayout(210, 297, 0, 0, 100, 50, 0, 0, 3, 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LabelLayout(210, 297, 0, 0, 50, 100, 0, 0, 2, 3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LabelLayout(210, 297, 0, 0, 50, 50, 0, 0, 0, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LabelLayout(210, 297, 0, 0, -1, 50, 0, 0, 1, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LabelLayout.a4ThreeByEight().slot(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LabelLayout.a4ThreeByEight().pagesNeeded(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void customGeometryFromPropertiesProducesValidGrid() {
        // US Letter (215.9 x 279.4 mm), 2 x 5 labels of 101.6 x 50.8 mm
        var custom = new LabelLayout(215.9, 279.4, 4.0, 12.7, 101.6, 50.8, 4.7, 0.0, 2, 5);
        assertThat(custom.perPage()).isEqualTo(10);
        assertThat(custom.pagesNeeded(11)).isEqualTo(2);

        List<LabelLayout.Slot> slots = custom.slots(20);
        assertThat(slots).hasSize(20);
        for (var s : slots) {
            assertThat(s.x()).isGreaterThanOrEqualTo(0);
            assertThat(s.y()).isGreaterThanOrEqualTo(0);
            assertThat(s.x() + s.width()).isLessThanOrEqualTo(custom.pageWidth() + 1e-6);
            assertThat(s.y() + s.height()).isLessThanOrEqualTo(custom.pageHeight() + 1e-6);
        }
    }
}
