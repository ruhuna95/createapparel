package com.rexhub.createapparel.commerce;

import com.rexhub.createapparel.config.ModConfigs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

public record Currency(String unit, int scale) {
    private static final class Coins {
        static final Map<Item, Integer> VALUES = NumismaticsCoins.load();
    }

    public Currency {
        if (scale < 1) throw new IllegalArgumentException("Invalid currency scale");
    }

    public static Currency current() {
        var config = ModConfigs.SERVER.economy;
        return ModList.get().isLoaded("numismatics") ? new Currency("Spur", config.spurs.get())
                : new Currency(config.currencyItem.get(), config.currencyAmount.get());
    }

    public int price(BigDecimal cost, int yield) {
        if (cost.signum() <= 0 || yield <= 0) throw new IllegalArgumentException("Invalid price");
        return cost.multiply(BigDecimal.valueOf(scale)).divide(BigDecimal.valueOf(yield), 0, RoundingMode.CEILING).intValueExact();
    }

    public long maxConvertible() {
        return Long.MAX_VALUE / EconomyConfig.MAX_SCALE * scale;
    }

    public long convert(long amount, Currency previous) {
        if (amount < 0) throw new IllegalArgumentException("Negative balance");
        if (scale == previous.scale) return amount;
        return BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(scale))
                .divide(BigDecimal.valueOf(previous.scale), 0, RoundingMode.DOWN).longValueExact();
    }

    public long value(ItemStack payment, int count) {
        if (payment.isEmpty() || count <= 0) return 0;
        int denomination = unit.equals("Spur") && ModList.get().isLoaded("numismatics")
                ? Coins.VALUES.getOrDefault(payment.getItem(), 0)
                : payment.is(baseItem()) ? 1 : 0;
        return Math.multiplyExact((long) denomination, count);
    }

    public Item baseItem() {
        if (unit.equals("Spur") && ModList.get().isLoaded("numismatics"))
            return Coins.VALUES.entrySet().stream().filter(e -> e.getValue() == 1).map(Map.Entry::getKey).findFirst().orElse(Items.AIR);
        var key = ResourceLocation.tryParse(unit);
        var item = key == null ? null : ForgeRegistries.ITEMS.getValue(key);
        return item == null ? Items.AIR : item;
    }

    public void save(CompoundTag tag) {
        tag.putInt("EconomyVersion", 1);
        tag.putString("Currency", unit);
        tag.putInt("Scale", scale);
    }

    public static Currency read(CompoundTag tag) {
        return tag.getInt("Scale") > 0 ? new Currency(tag.getString("Currency"), tag.getInt("Scale")) : current();
    }
}
