package com.rexhub.createapparel.apparel;

import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArmorVisibilityTest {
    @Test
    void allMasksControlOnlyTheRequestedArmorPieces() {
        for (int mask = 0; mask < 16; mask++) {
            assertEquals((mask & 1) == 0, ArmorVisibilitySlot.hidden(mask, EquipmentSlot.HEAD));
            assertEquals((mask & 2) == 0, ArmorVisibilitySlot.hidden(mask, EquipmentSlot.CHEST));
            assertEquals((mask & 4) == 0, ArmorVisibilitySlot.hidden(mask, EquipmentSlot.LEGS));
            assertEquals((mask & 8) == 0, ArmorVisibilitySlot.hidden(mask, EquipmentSlot.FEET));
            assertFalse(ArmorVisibilitySlot.hidden(mask, EquipmentSlot.MAINHAND));
            assertFalse(ArmorVisibilitySlot.hidden(mask, EquipmentSlot.OFFHAND));
            for (var slot : ArmorVisibilitySlot.values()) {
                int changed = slot.set(mask, !slot.visible(mask));
                assertEquals(1, Integer.bitCount(mask ^ changed));
                assertEquals(changed, slot.set(changed, !slot.visible(mask)));
                assertEquals(mask, slot.set(changed, slot.visible(mask)));
            }
        }
    }
}
