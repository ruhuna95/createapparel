package com.rexhub.createapparel.perf.mixin;

import com.mojang.blaze3d.vertex.*;
import com.rexhub.createapparel.perf.BatchTrace;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=MultiBufferSource.BufferSource.class,remap=false)
abstract class MaterialRequests {
    @Inject(method="getBuffer",at=@At("HEAD"))
    private void apparel$request(RenderType type, CallbackInfoReturnable<VertexConsumer> ci){BatchTrace.request(type);}
    @Inject(method="getBuffer",at=@At("RETURN"))
    private void apparel$requested(RenderType type, CallbackInfoReturnable<VertexConsumer> ci){BatchTrace.requested(type);}
}

@Mixin(value=RenderType.class,remap=false)
abstract class MaterialBatches {
    @Inject(method="end",at=@At("HEAD"))
    private void apparel$begin(CallbackInfo ci){BatchTrace.beginBatch(this);}
    @Inject(method="end",at=@At("RETURN"))
    private void apparel$finish(CallbackInfo ci){BatchTrace.endBatch();}
}

@Mixin(value=VertexBuffer.class,remap=false)
abstract class MaterialTransfer {
    @Inject(method="upload",at=@At("HEAD"))
    private void apparel$upload(BufferBuilder.RenderedBuffer buffer, CallbackInfo ci){
        var state=buffer.drawState();
        BatchTrace.upload(state.vertexCount(),state.format().getVertexSize());
    }
    @Inject(method="upload",at=@At("RETURN"))
    private void apparel$uploaded(CallbackInfo ci){BatchTrace.uploaded();}
}

@Mixin(value=com.mojang.blaze3d.platform.GlStateManager.class,remap=false)
abstract class MaterialCalls {
    @Inject(method="_glBufferData(ILjava/nio/ByteBuffer;I)V",at=@At("HEAD"))
    private static void apparel$data(int target,java.nio.ByteBuffer bytes,int hint,CallbackInfo ci){BatchTrace.data(bytes.remaining());}
    @Inject(method="_glBufferData(ILjava/nio/ByteBuffer;I)V",at=@At("RETURN"))
    private static void apparel$sent(CallbackInfo ci){BatchTrace.sent();}
    @Inject(method="_drawElements",at=@At("HEAD"))
    private static void apparel$draw(CallbackInfo ci){BatchTrace.draw();}
    @Inject(method="_drawElements",at=@At("RETURN"))
    private static void apparel$drawn(CallbackInfo ci){BatchTrace.drawn();}
    @Inject(method="_bindTexture",at=@At("HEAD"))
    private static void apparel$bind(CallbackInfo ci){BatchTrace.bind();}
}
