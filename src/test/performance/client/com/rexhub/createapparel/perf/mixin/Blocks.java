package com.rexhub.createapparel.perf.mixin;

import com.rexhub.createapparel.perf.Trace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher.class,remap=false)
abstract class Blocks {
    @Inject(method="render",at=@At("HEAD"))
    private void apparel$blockEntityHEAD(CallbackInfo ci) {
        Trace.enter("blockEntity");
    }
    @Inject(method="render",at=@At("RETURN"))
    private void apparel$blockEntityRETURN(CallbackInfo ci) {
        Trace.exit();
    }
}
