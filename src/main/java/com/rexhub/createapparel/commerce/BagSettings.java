package com.rexhub.createapparel.commerce;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.List;
import java.util.function.IntUnaryOperator;

public record BagSettings(int size, int color, int rare) {
    public static final int NONE = 0;
    public static final int RANDOM_RARE = 1;
    public static final int FIRST_DESIGN = 2;
    public static final int NORMAL_COUNT = 64;
    public static final List<String> LOGOS = List.of("creeper", "darcy", "evan", "jinx", "kryppers", "simi", "starlotte", "thunder", "up", "vector");
    public static final BagSettings RANDOM = new BagSettings(-1, -1, RANDOM_RARE);

    public boolean valid() {
        return size >= -1 && size < 4 && color >= -1 && color < 16
                && rare >= NONE && rare < FIRST_DESIGN + LOGOS.size();
    }

    public int choose(IntUnaryOperator random) {
        if (rare >= FIRST_DESIGN) return NORMAL_COUNT + rare - FIRST_DESIGN;
        if (rare == RANDOM_RARE && random.applyAsInt(7500) == 0) return NORMAL_COUNT + random.applyAsInt(LOGOS.size());
        return (size < 0 ? random.applyAsInt(4) : size) * 16 + (color < 0 ? random.applyAsInt(16) : color);
    }

    public static BagSettings load(CompoundTag tag) {
        if (!tag.contains("BagSize")) return RANDOM;
        int rare = tag.contains("BagDesign", Tag.TAG_ANY_NUMERIC) ? tag.getInt("BagDesign")
                : tag.getBoolean("Rare") ? RANDOM_RARE : NONE;
        var settings = new BagSettings(tag.getInt("BagSize"), tag.getInt("BagColor"), rare);
        return settings.valid() ? settings : RANDOM;
    }

    public void save(CompoundTag tag) {
        tag.putInt("BagSize", size);
        tag.putInt("BagColor", color);
        tag.putInt("BagDesign", rare);
        tag.remove("Rare");
    }
}
