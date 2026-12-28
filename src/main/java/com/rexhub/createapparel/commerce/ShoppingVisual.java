package com.rexhub.createapparel.commerce;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public record ShoppingVisual(ItemStack item, Motion motion, long end) {
    public enum Motion { CARRY, HANDOFF, EAT, DRINK }
    public static final ShoppingVisual NONE = new ShoppingVisual(ItemStack.EMPTY, Motion.CARRY, 0);
    public static final int MEAL_TICKS = 40;
    public static final int HANDOFF_TICKS = 6;

    public static ShoppingVisual of(ItemStack source, Motion motion, long end) {
        if (source.isEmpty()) return NONE;
        var display = new ItemStack(source.getItem());
        if (motion == Motion.EAT || motion == Motion.DRINK) {
            display.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA, source.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA));
            display.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, source.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS));
        }
        return new ShoppingVisual(display, motion, end);
    }

    public CompoundTag save(net.minecraft.core.HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (item.isEmpty()) return tag;
        tag.put("Item", item.save(registries));
        tag.putString("Motion", motion.name());
        tag.putLong("End", end);
        return tag;
    }

    public static ShoppingVisual read(net.minecraft.core.HolderLookup.Provider registries, CompoundTag tag) {
        if (tag.isEmpty()) return NONE;
        return new ShoppingVisual(ItemStack.parseOptional(registries, tag.getCompound("Item")), Motion.valueOf(tag.getString("Motion")), tag.getLong("End"));
    }
}
