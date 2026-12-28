package com.rexhub.createapparel.apparel;

import net.minecraft.world.entity.EquipmentSlot;

import java.util.Locale;

public enum ArmorVisibilitySlot {
    HELMET(EquipmentSlot.HEAD, 1),
    CHESTPLATE(EquipmentSlot.CHEST, 2),
    LEGGINGS(EquipmentSlot.LEGS, 4),
    BOOTS(EquipmentSlot.FEET, 8);

    public static final int ALL = 15;
    private final EquipmentSlot equipmentSlot;
    private final int bit;

    ArmorVisibilitySlot(EquipmentSlot equipmentSlot, int bit) {
        this.equipmentSlot = equipmentSlot;
        this.bit = bit;
    }

    public EquipmentSlot equipmentSlot() {
        return equipmentSlot;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean visible(int mask) {
        return (mask & bit) != 0;
    }

    public int set(int mask, boolean visible) {
        return visible ? mask | bit : mask & ~bit;
    }

    public static boolean hidden(int mask, EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> !HELMET.visible(mask);
            case CHEST -> !CHESTPLATE.visible(mask);
            case LEGS -> !LEGGINGS.visible(mask);
            case FEET -> !BOOTS.visible(mask);
            default -> false;
        };
    }
}
