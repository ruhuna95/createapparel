package com.rexhub.createapparel.citizen.population;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rexhub.createapparel.entity.Citizen;
import com.rexhub.createapparel.perf.IdenticalCloth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.*;

final class NearChecks {
    static int checked;

    static void run(Minecraft mc) {
        checked=0;
        var target=new TextureTarget(256,320,true,Minecraft.ON_OSX);
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());
        var view=RenderSystem.getModelViewStack();
        view.pushPose();
        var ids=new ArrayList<ResourceLocation>();
        try {
            view.setIdentity();
            view.translate(0,0,-2000);
            RenderSystem.applyModelViewMatrix();
            mc.gameRenderer.resetProjectionMatrix(new Matrix4f().setOrtho(0,256,320,0,1000,3000));
            target.setClearColor(.12F,.15F,.18F,1);
            var buffers=mc.renderBuffers().bufferSource();
            MultiBufferSource custom=buffers::getBuffer;
            if(IdenticalCloth.wrap(custom)!=custom) throw new AssertionError("Custom source intercepted");
            for(int i=0;i<3;i++){
                var image=new NativeImage(2,2,false);
                image.setPixelRGBA(0,0,0xff66ee11);
                image.setPixelRGBA(0,1,0x804040ee);
                image.setPixelRGBA(1,0,0xff0088ff);
                image.setPixelRGBA(1,1,i==2?0xffffffff:0);
                var id=ResourceLocation.fromNamespaceAndPath("createapparel","qa/edge_"+i);
                ids.add(id);
                var texture=new DynamicTexture(image);
                mc.getTextureManager().register(id,texture);
                IdenticalCloth.register(id,texture);
            }
            compare(target,()->edges(buffers,ids));
            int count=0;
            for(var citizen:CitizenRenderClientChecks.clientCitizens()) {
                if(++count>8)break;
                for(int light:new int[]{LightTexture.FULL_BRIGHT,LightTexture.pack(7,11)}){
                    int hurt=citizen.hurtTime;
                    try {
                        if(light!=LightTexture.FULL_BRIGHT) citizen.hurtTime=4;
                        compare(target,()->draw(mc,buffers,citizen,light));
                    } finally {citizen.hurtTime=hurt;}
                }
            }
            if(checked!=17) throw new AssertionError("Incomplete near checks "+checked);
        } finally {
            IdenticalCloth.bypass=false;
            for(var id:ids) {
                IdenticalCloth.release(id);
                mc.getTextureManager().release(id);
            }
            view.popPose();
            RenderSystem.applyModelViewMatrix();
            mc.gameRenderer.resetProjectionMatrix(projection);
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void compare(TextureTarget target,Runnable render) {
        int[] original=new int[256*320];
        for(boolean reference:new boolean[]{true,false}) {
            IdenticalCloth.bypass=reference;
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            render.run();
            try(var image=Screenshot.takeScreenshot(target)){
                int foreground=0;
                for(int i=0;i<original.length;i++){
                    int pixel=image.getPixelRGBA(i%256,i/256);
                    if(pixel!=image.getPixelRGBA(0,0))foreground++;
                    if(reference)original[i]=pixel;
                    else if(original[i]!=pixel)throw new AssertionError("Near difference "+checked+" at "+i);
                }
                if(foreground<100)throw new AssertionError("Empty near frame");
            }
        }
        checked++;
    }

    private static void draw(Minecraft mc,MultiBufferSource.BufferSource source,Citizen entity,int light) {
        var pose=new PoseStack();
        pose.translate(128,280,0);
        pose.scale(110,-110,110);
        mc.getEntityRenderDispatcher().getRenderer(entity).render(entity,0,.6F,pose,source,light);
        source.endBatch();
    }

    private static void edges(MultiBufferSource.BufferSource parent,List<ResourceLocation> ids) {
        var source=IdenticalCloth.wrap(parent);
        for(int i=0;i<4;i++) {
            var id=ids.get(i%3);
            boolean alpha=i==3;
            if(source instanceof IdenticalCloth group) group.select(id,alpha);
            var consumer=source.getBuffer(alpha?RenderType.entityTranslucent(id):RenderType.entityCutoutNoCull(id));
            int x=8+60*i;
            for(int j=0;j<4;j++) {
                int dx=j>=2?1:0,dy=j==1||j==2?1:0;
                consumer.vertex(x+dx*60,40+dy*240,0,1,1,1,1,-1+dx*3,-1+dy*3,
                        OverlayTexture.NO_OVERLAY,LightTexture.FULL_BRIGHT,0,0,1);
            }
        }
        parent.endBatch();
    }
}
