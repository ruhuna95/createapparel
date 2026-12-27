package com.rexhub.createapparel.perf.mixin;

import com.rexhub.createapparel.perf.Trace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=com.mojang.blaze3d.platform.GlStateManager.class,remap=false)
abstract class Draws {
    @Inject(method="_drawElements",at=@At("HEAD"))
    private static void apparel$drawHEAD(CallbackInfo ci) {
        Trace.enter("draw");
    }
    @Inject(method="_drawElements",at=@At("RETURN"))
    private static void apparel$drawRETURN(CallbackInfo ci) {
        Trace.exit();
    }
}
