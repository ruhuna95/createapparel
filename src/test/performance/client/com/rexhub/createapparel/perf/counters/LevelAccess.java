package com.rexhub.createapparel.perf.counters;

import com.rexhub.createapparel.perf.CommerceTrace;
import com.rexhub.createapparel.perf.Probe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, remap = false)
abstract class LevelAccess {
    @Inject(method = "getBlockEntity", at = @At("HEAD"))
    private void apparel$block(CallbackInfoReturnable<?> ci) {
        if (Probe.measuringServer()) CommerceTrace.add("blockLookups", 1);
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"))
    private void apparel$chunk(CallbackInfoReturnable<?> ci) {
        if (Probe.measuringServer()) CommerceTrace.add("chunkAccess", 1);
    }

    @Inject(method = {
            "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
            "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
    }, at = @At("HEAD"))
    private void apparel$entities(CallbackInfoReturnable<?> ci) {
        if (Probe.measuringServer()) CommerceTrace.add("entityQueries", 1);
    }
}
