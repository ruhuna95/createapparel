package com.rexhub.createapparel.perf.mixin;

import com.rexhub.createapparel.perf.SectionProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="net.minecraft.client.renderer.chunk.ChunkRenderDispatcher$RenderChunk$RebuildTask", remap=false)
abstract class Rebuild {
    @Unique private long apparel$start;

    @Inject(method="compile", at=@At("HEAD"))
    private void apparel$begin(CallbackInfoReturnable<?> ci) { apparel$start = SectionProbe.begin(); }

    @Inject(method="compile", at=@At("RETURN"))
    private void apparel$end(CallbackInfoReturnable<?> ci) { SectionProbe.end(apparel$start); }
}
