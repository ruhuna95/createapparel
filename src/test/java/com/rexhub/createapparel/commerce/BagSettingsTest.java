package com.rexhub.createapparel.commerce;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BagSettingsTest {
    @Test void rareFirstAndIndependentAxes() {
        assertEquals(64, BagSettings.RANDOM.choose(n -> 0));
        assertEquals(73, new BagSettings(3, 5, BagSettings.RANDOM_RARE).choose(n -> n == 7500 ? 0 : n - 1));
        assertEquals(53, new BagSettings(3, 5, BagSettings.RANDOM_RARE).choose(n -> 1));
        assertEquals(63, new BagSettings(-1, -1, BagSettings.NONE).choose(n -> n - 1));
        for (int i = 0; i < 64; i++) {
            var tag = new CompoundTag();
            new BagSettings(i / 16, i % 16, BagSettings.NONE).save(tag);
            assertEquals(i, BagSettings.load(tag).choose(n -> fail("Unexpected roll")));
        }
    }

    @Test void fixedDesignsOverrideSizeAndColorAndRoundTrip() {
        for (int i = 0; i < BagSettings.LOGOS.size(); i++) {
            var settings = new BagSettings(0, 12, BagSettings.FIRST_DESIGN + i);
            var tag = new CompoundTag();
            settings.save(tag);
            tag.putBoolean("Rare", false);
            assertEquals(settings, BagSettings.load(tag));
            assertEquals(64 + i, settings.choose(n -> fail("Fixed design must not roll")));
        }
    }

    @Test void legacyFlagsAndInvalidDesigns() {
        var tag = new CompoundTag();
        tag.putInt("BagSize", 2);
        tag.putInt("BagColor", 5);
        tag.putBoolean("Rare", true);
        assertEquals(new BagSettings(2, 5, BagSettings.RANDOM_RARE), BagSettings.load(tag));
        tag.putBoolean("Rare", false);
        assertEquals(new BagSettings(2, 5, BagSettings.NONE), BagSettings.load(tag));
        for (int invalid : new int[] {-1, 12, 127}) {
            tag.putInt("BagDesign", invalid);
            assertFalse(new BagSettings(2, 5, invalid).valid());
            assertEquals(BagSettings.RANDOM, BagSettings.load(tag));
        }
    }
}
