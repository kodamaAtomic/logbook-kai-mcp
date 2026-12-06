package logbookmcp.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;

import org.junit.jupiter.api.Test;

class MastersTest {

    private final Masters m = Masters.build(Fixtures.snapshot());

    @Test
    void names() {
        assertEquals("睦月", m.shipName(1));
        assertEquals("不明(99999)", m.shipName(99999));
        assertEquals("12.7cm連装砲", m.slotName(2));
    }

    @Test
    void equipLabel() {
        assertEquals("12.7cm連装砲★10", m.equipLabel(1001));
        assertNull(m.equipLabel(999999));
    }

    @Test
    void matchType() {
        assertEquals(Set.of(2), Masters.matchType("2", m.stype));
        assertEquals(Set.of(2), Masters.matchType("２", m.stype));
        assertEquals(Set.of(3), Masters.matchType("軽巡", m.stype));
        assertEquals(Set.of(), Masters.matchType("①", m.stype));
    }

    @Test
    void norm() {
        assertEquals("12.7cm", Masters.norm("１２．７ｃｍ"));
    }

    @Test
    void equipmentTypeId() {
        assertEquals(1, Masters.equipmentTypeId(m.slotMst.get(2)));
        assertNull(Masters.equipmentTypeId(null));
    }
}
