package com.rexhub.createapparel.commerce;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

final class NumismaticsCoins {
    private NumismaticsCoins() {}

    static Map<Item, Integer> load() {
        Map<Item, Integer> coins = new HashMap<>();
        try {
            Class<?> type = Class.forName("dev.ithundxr.createnumismatics.content.backend.Coin");
            var stack = type.getMethod("asStack");
            var value = type.getField("value");
            for (Object coin : type.getEnumConstants()) {
                ItemStack example = (ItemStack) stack.invoke(coin);
                int amount = value.getInt(coin);
                if (example.isEmpty() || amount <= 0) return Map.of();
                coins.put(example.getItem(), amount);
            }
            return Map.copyOf(coins);
        } catch (ReflectiveOperationException | LinkageError e) {
            com.mojang.logging.LogUtils.getLogger().error("Cannot resolve Numismatics coins", e);
            return Map.of();
        }
    }
}
