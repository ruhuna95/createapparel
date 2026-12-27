package com.rexhub.createapparel.perf.mixin;

import com.rexhub.createapparel.perf.Trace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=net.minecraft.client.renderer.LevelRenderer.class,remap=false)
abstract class World {
    @Inject(method="renderChunkLayer",at=@At("HEAD"))
    private void apparel$terrainHEAD(CallbackInfo ci) {
        Trace.enter("terrain");
    }
    @Inject(method="renderChunkLayer",at=@At("RETURN"))
    private void apparel$terrainRETURN(CallbackInfo ci) {
        Trace.exit();
    }
    @Inject(method="renderEntity",at=@At("HEAD"))
    private void apparel$entityHEAD(CallbackInfo ci) {
        Trace.enter("entity");
    }
    @Inject(method="renderEntity",at=@At("RETURN"))
    private void apparel$entityRETURN(CallbackInfo ci) {
        Trace.exit();
    }
}
