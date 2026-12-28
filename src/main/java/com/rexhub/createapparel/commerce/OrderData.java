package com.rexhub.createapparel.commerce;

import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

import java.util.List;

final class OrderData {
    private OrderData() {}

    static CompoundTag save(HolderLookup.Provider registries, List<BigItemStack> goods) {
        return (CompoundTag) PackageOrder.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE),
                new PackageOrder(goods)).getOrThrow();
    }

    static PackageOrder read(HolderLookup.Provider registries, CompoundTag tag) {
        return PackageOrder.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
                .result().orElseGet(PackageOrder::empty);
    }
}
