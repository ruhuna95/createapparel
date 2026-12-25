package com.rexhub.createapparel.fashion;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import javax.annotation.Nullable;
import java.util.UUID;

public record PurchasedRegisterRef(UUID displayId, UUID network, int line, ResourceLocation dimension, BlockPos lastKnownPos) {
    public PurchasedRegisterRef { lastKnownPos = lastKnownPos.immutable(); }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Display", displayId);
        tag.putUUID("Network", network);
        tag.putInt("Line", line);
        tag.putString("Dimension", dimension.toString());
        tag.putLong("Pos", lastKnownPos.asLong());
        return tag;
    }
    @Nullable public static PurchasedRegisterRef load(CompoundTag tag) {
        var dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
        return tag.hasUUID("Display") && tag.hasUUID("Network") && tag.contains("Line", 3) && dimension != null && tag.contains("Pos", CompoundTag.TAG_LONG)
                ? new PurchasedRegisterRef(tag.getUUID("Display"), tag.getUUID("Network"), tag.getInt("Line"), dimension, BlockPos.of(tag.getLong("Pos"))) : null;
    }
    @Nullable public com.rexhub.createapparel.commerce.Offer resolve(ServerLevel level) {
        if (!level.dimension().location().equals(dimension) || !level.hasChunk(lastKnownPos.getX() >> 4, lastKnownPos.getZ() >> 4)) return null;
        var entity = level.getEntity(displayId);
        var offers = entity instanceof com.rexhub.createapparel.entity.Mannequin mannequin
                ? com.rexhub.createapparel.commerce.Offer.from(mannequin)
                : com.rexhub.createapparel.commerce.Offer.at(level, lastKnownPos);
        return offers.stream().filter(o -> equals(o.source())).findFirst().orElse(null);
    }
}
