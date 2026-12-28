package com.rexhub.createapparel.commerce;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import net.minecraft.nbt.CompoundTag;
import static org.junit.jupiter.api.Assertions.*;

class CurrencyTest {
    @Test void roundOnlyTheFinishedProduct() {
        var emerald = new Currency("minecraft:emerald", 1);
        var spur = new Currency("Spur", 8);
        assertEquals(2, emerald.price(new BigDecimal("1.875"), 1));
        assertEquals(15, spur.price(new BigDecimal("1.875"), 1));
        assertEquals(240, spur.price(BigDecimal.valueOf(30), 1));
        assertEquals(1, emerald.price(BigDecimal.valueOf(3), 4));
        assertThrows(ArithmeticException.class, () -> spur.price(BigDecimal.valueOf(Integer.MAX_VALUE), 1));
        assertThrows(IllegalArgumentException.class, () -> emerald.price(BigDecimal.ZERO, 1));
    }

    @Test void migrateOnceAndNeverMintRemainders() {
        var iron = new Currency("minecraft:iron_ingot", 4);
        var spur = new Currency("Spur", 16);
        var tag = new CompoundTag();
        iron.save(tag);
        long balance = spur.convert(20, Currency.read(tag));
        assertEquals(80, balance);
        spur.save(tag);
        assertEquals(balance, spur.convert(balance, Currency.read(tag)));
        assertEquals(20, iron.convert(83, spur));
        assertEquals(0, iron.convert(0, spur));
        assertThrows(ArithmeticException.class, () -> spur.convert(Long.MAX_VALUE, iron));
    }

    @Test void commandLimitCanBeConvertedToTheLargestConfiguredScale() {
        var unit = new Currency("minecraft:emerald", 1);
        var largest = new Currency("Spur", EconomyConfig.MAX_SCALE);
        assertEquals(largest.maxConvertible(), largest.convert(unit.maxConvertible(), unit));
        assertThrows(ArithmeticException.class, () -> largest.convert(unit.maxConvertible() + 1, unit));
    }
}
